package com.mathboard.nativeapp

import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/** Only available to the isolated debug process. */
class ReferenceTestProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, columns: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) =
        MatrixCursor(requireNotNull(columns)).apply {
            for(i in 200 downTo 1) addRow(arrayOf<Any>(i.toString(),"题$i.png","image/png",i.toLong()))
        }
    override fun openFile(uri: Uri, mode: String) =
        ParcelFileDescriptor.open(File(requireNotNull(context).cacheDir,"plot0.png"),ParcelFileDescriptor.MODE_READ_ONLY)
    override fun insert(uri:Uri,values:ContentValues?): Uri? = null
    override fun delete(uri:Uri,s:String?,args:Array<out String>?) = 0
    override fun update(uri:Uri,v:ContentValues?,s:String?,args:Array<out String>?) = 0
}
