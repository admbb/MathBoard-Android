package com.mathboard.nativeapp.collab

import com.mathboard.nativeapp.MainActivity
import com.mathboard.nativeapp.model.*
import java.io.File
import java.util.Base64
import kotlinx.serialization.json.*

internal class RoomAssets(private val activity:MainActivity,private val client:LanCollabClient) {
    private val art=File(activity.filesDir,"notebook_art")
    private val repo=activity.repository
    private val sent=mutableMapOf<String,String>()
    private val received=mutableMapOf<String,String>()
    private fun sendFile(f:File):String=sent.getOrPut(f.absolutePath) {
        require(f.length() in 1..41943012)
        client.upload(f.readBytes())
    }
    private fun receiveFile(hash:String,pdf:Boolean):String=received.getOrPut("$pdf:$hash") {
        val bytes=client.download(hash)
        val id=sha(bytes)
        val f=if(pdf) repo.getPdfFile("$id.pdf") else File(art,id)
        if(!f.exists()) {
            val tmp=File.createTempFile("room",".part",f.parentFile)
            try { tmp.writeBytes(bytes); check(tmp.renameTo(f)||f.exists()) } finally { tmp.delete() }
        }
        f.name
    }
    fun page(p:NotePage,out:Boolean):NotePage {
        require(safeId.matches(p.id))
        val pdf=p.pdfFileName?.let {
            if(out) { require(File(it).name==it);sendFile(repo.getPdfFile(it)) } else receiveFile(it,true)
        }
        val artwork=p.artwork?.let {
            if(BookCover.entries.any { cover->cover.name==it }) it
            else if(out) { require(safeId.matches(it));sendFile(File(art,it)) } else receiveFile(it,false)
        }
        return NotePage(p.id,p.paperStyle,p.bookmarked,pdf,p.pdfPageIndex,artwork=artwork,
            version=p.version,versionNonce=p.versionNonce)
    }
    fun element(obj:JsonObject,out:Boolean):JsonObject {
        val v=obj.getValue("value").jsonObject.toMutableMap()
        if (out) {
            val mesh = v["inkMeshB64"]?.jsonPrimitive?.content.orEmpty()
            if (mesh.isNotEmpty()) {
                v.remove("inkMeshB64")
                v["meshBlob"] = JsonPrimitive(client.upload(Base64.getDecoder().decode(mesh)))
            }
        } else {
            v.remove("meshBlob")?.jsonPrimitive?.content?.let { hash ->
                v["inkMeshB64"] = JsonPrimitive(Base64.getEncoder().encodeToString(client.download(hash)))
            }
        }
        v["blobKey"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }?.let {
            v["blobKey"]=JsonPrimitive(if(out) client.upload(Base64.getMimeDecoder().decode(it))
                else Base64.getEncoder().encodeToString(client.download(it)))
        }
        v["ggbFileName"]?.jsonPrimitive?.content?.let {
            v["ggbFileName"]=JsonPrimitive(if(out) client.upload(repo.ggbStore.read(it))
                else repo.ggbStore.store(client.download(it)))
        }
        return JsonObject(obj+("value" to JsonObject(v)))
    }
}
