package com.mathboard.nativeapp

import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.network.WebDavClient
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DavArchiveTest {
    @Test fun incrementalRestoreAndConflict() {
        val dir=Files.createTempDirectory("dav").toFile()
        try {
            val remote=mutableMapOf<String,ByteArray>()
            val puts=mutableListOf<String>()
            val transport=OkHttpClient.Builder().addInterceptor { chain->
                val r=chain.request()
                check(r.header("Authorization")?.startsWith("Basic ")==true)
                val path=r.url.encodedPath
                val bytes=remote[path]
                val etag=bytes?.let { "\""+digest(it)+"\"" }
                val res=Response.Builder().request(r).protocol(Protocol.HTTP_1_1).message("test")
                    .code(200).body("".toResponseBody())
                when(r.method) {
                    "GET","HEAD" -> if(bytes==null) res.code(404) else res.header("ETag",etag!!).body(bytes.toResponseBody())
                    "PUT" -> {
                        if(path.endsWith("/manifest.json")) {
                            if(bytes==null) assertEquals("*",r.header("If-None-Match"))
                            else assertEquals(etag,r.header("If-Match"))
                        }
                        val buffer=okio.Buffer()
                        r.body!!.writeTo(buffer)
                        remote[path]=buffer.readByteArray()
                        puts.add(path)
                    }
                    "MKCOL" -> res.code(201)
                    "DELETE" -> remote.remove(path)
                    "PROPFIND" -> {
                        val rows=remote.keys.filter { it.startsWith(path) }.joinToString("") { "<d:response><d:href>$it</d:href></d:response>" }
                        res.body("""<d:multistatus xmlns:d="DAV:">$rows</d:multistatus>""".toResponseBody())
                    }
                    else -> error("unexpected method")
                }
                res.build()
            }.build()
            val s=DavSettings("https://example.invalid/vault/","test","test")
            val client=WebDavClient(s.url,s.user,s.password,transport)
            val store=PagedStore(File(dir,"mathboard_notebooks"),MediaBlobStore(File(dir,"mathboard_blobs")))
            val archive=DavArchive(dir,store::version)
            val book=NotebookDoc(pages=MutableList(50){NotePage()})
            book.pages.forEach { it.images.add(ImageCard(x=5f,y=10f,imageBase64="AQID")) }
            val id=book.id
            store.save(book)
            archive.backup(id,s,client)
            assertEquals(50,puts.count { "/pages/" in it })
            assertEquals(1,puts.count { "/blobs/" in it })
            val version=archive.remote(id,client).single()
            val original=book.snapshot()
            puts.clear()
            book.pages[22].tapes.add(TapeMask(x=1f,y=3f,width=24f,height=8f))
            store.save(book)
            archive.backup(id,s,client)
            assertEquals(1,puts.count { "/pages/" in it })
            assertEquals(0,puts.count { "/blobs/" in it })
            val other=File(dir,"new-device")
            val reader=PagedStore(File(other,"mathboard_notebooks"),MediaBlobStore(File(other,"mathboard_blobs")))
            assertEquals(original,DavArchive(other,reader::version).load(id,version,client))
            val head=remote.keys.single { it.endsWith("/manifest.json") }
            remote[head]=remote.getValue(head).decodeToString().replace(book.title,"异地版本").encodeToByteArray()
            archive.backup(id,s,client)
            val conflict=archive.remote(id,client).single { "_conflict_" in it }
            assertEquals("异地版本",archive.load(id,conflict,client).title)
        } finally { dir.deleteRecursively() }
    }
}
