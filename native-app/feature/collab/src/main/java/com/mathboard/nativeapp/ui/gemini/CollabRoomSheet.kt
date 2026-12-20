package com.mathboard.nativeapp.ui.gemini

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.net.nsd.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.*
import com.mathboard.nativeapp.collab.*
import com.mathboard.nativeapp.collab.host.LocalNetworkResolver
import kotlinx.coroutines.*

@Suppress("DEPRECATION")
private fun discover(ctx:Context,found:(String)->Unit):()->Unit {
    val nsd=ctx.getSystemService(NsdManager::class.java)
    val listener=object:NsdManager.DiscoveryListener {
        override fun onServiceFound(info:NsdServiceInfo) {
            runCatching { nsd.resolveService(info,object:NsdManager.ResolveListener {
                override fun onResolveFailed(s:NsdServiceInfo,c:Int) {}
                override fun onServiceResolved(s:NsdServiceInfo) {
                    if(s.host is java.net.Inet4Address) found("http://"+s.host.hostAddress+":"+s.port)
                }
            }) }
        }
        override fun onServiceLost(info:NsdServiceInfo) {}
        override fun onDiscoveryStarted(s:String) {}
        override fun onDiscoveryStopped(s:String) {}
        override fun onStartDiscoveryFailed(s:String,c:Int) {}
        override fun onStopDiscoveryFailed(s:String,c:Int) {}
    }
    runCatching {nsd.discoverServices("_mathboard._tcp.",NsdManager.PROTOCOL_DNS_SD,listener)}
    return {runCatching {nsd.stopServiceDiscovery(listener)}}
}

private fun readCode(ctx:Context,uri:Uri):String {
    val b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver,uri)) { decoder,info,_ ->
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSampleSize((maxOf(info.size.width,info.size.height)/1200).coerceAtLeast(1))
    }
    val pixels=IntArray(b.width*b.height)
    b.getPixels(pixels,0,b.width,0,0,b.width,b.height)
    return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width,b.height,pixels)))).text
}

@Composable internal fun CollabRoomSheet(room:CollabSessionController) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(android.os.Build.MODEL) }
    var entry by remember { mutableStateOf("") }
    var encrypt by remember { mutableStateOf(false) }
    var localHost by remember { mutableStateOf(true) }
    var addresses by remember { mutableStateOf(emptyList<com.mathboard.nativeapp.collab.host.LocalAddress>()) }
    var selectedAddress by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            addresses = withContext(Dispatchers.IO) { runCatching { LocalNetworkResolver.addresses() }.getOrDefault(emptyList()) }
            if (addresses.none { it.address == selectedAddress }) selectedAddress = addresses.firstOrNull()?.address.orEmpty()
            delay(5000)
        }
    }
    fun decode(uri:Uri) {
        scope.launch {
            runCatching {withContext(Dispatchers.IO) {try {readCode(ctx,uri)} finally {
                if(uri.authority==ctx.packageName+".roomqr") java.io.File(ctx.cacheDir,"room-qr/scan.jpg").delete()
            }}}
                .onSuccess { entry=it }.onFailure {room.status="无法识别二维码"}
        }
    }
    val scan=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(::decode) }
    var pendingLocalStart by remember { mutableStateOf<Triple<String,String,String>?>(null) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingLocalStart?.let { (address, displayName, key) ->
            pendingLocalStart = null
            if (!granted) Toast.makeText(ctx, "未开启通知权限，切后台后系统可能回收协作服务", Toast.LENGTH_LONG).show()
            if (!room.running && !room.hosting) room.startLocal(address, displayName, key)
        }
    }
    val capture=remember {
        val dir=java.io.File(ctx.cacheDir,"room-qr").apply { mkdirs() }
        androidx.core.content.FileProvider.getUriForFile(ctx,ctx.packageName+".roomqr",java.io.File(dir,"scan.jpg"))
    }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok->
        if(ok) decode(capture)
    }
    if(!room.running && !room.hosting) {
        var discovered by remember { mutableStateOf("") }
        DisposableEffect(Unit) {
            val stop=discover(ctx) { scope.launch { discovered=it;if(url.isBlank()) url=it } }
            onDispose {stop()}
        }
        GeminiSectionCard {
        GeminiSectionTitle("创建房间")
        GeminiSegmentedTabs(listOf("本机建房", "独立中继"), if (localHost) 0 else 1,
            onSelect = { localHost = it == 0 })
        if (localHost) {
            Text("本机地址")
            Text("本机建房会增加耗电，处理器最多保活 6 小时。长时间授课建议接入电源，结束后请退出房间。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (addresses.isEmpty()) Text("未发现局域网地址，请连接 Wi-Fi 或热点")
            addresses.forEach { address ->
                val selected = selectedAddress == address.address
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected, role = Role.RadioButton) { selectedAddress = address.address },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selected, onClick = null)
                    Text("${address.interfaceName} · ${address.address}")
                }
            }
            Text("其他设备需连接同一网络，部分公共 Wi-Fi 会阻止设备互访。", style = MaterialTheme.typography.bodySmall)
        }
        if (!localHost) {
            if(discovered.isNotBlank()) TextButton({url=discovered}) {Text("发现服务 · "+discovered)}
            OutlinedTextField(url,{url=it.trim()},Modifier.fillMaxWidth(),label={Text("中继地址 http://主机:8787")},singleLine=true,shape=GeminiTokens.FieldShape)
        }
        OutlinedTextField(name,{name=it.take(20)},Modifier.fillMaxWidth(),label={Text("显示名称")},singleLine=true,shape=GeminiTokens.FieldShape)
        Text("建房将分享当前整本笔记及附件。请使用可信局域网，默认仅观摩。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        GeminiSwitchRow("加密房间",encrypt,{encrypt=it})
        Row(verticalAlignment=Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Button({ if (localHost) {
                val key = if (encrypt) newKey() else ""
                if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    pendingLocalStart = Triple(selectedAddress, name, key)
                    notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else room.startLocal(selectedAddress, name, key)
            }
                else room.start(url,"",name,if(encrypt) newKey() else "") },
                enabled=if(localHost) pendingLocalStart == null && selectedAddress.isNotBlank() else url.isNotBlank()){Text("创建房间")}
        }
        }
        GeminiSectionCard {
        GeminiSectionTitle("加入房间")
        OutlinedTextField(entry,{entry=it.trim()},Modifier.fillMaxWidth(),label={Text("六位房间码或完整邀请链接")},singleLine=true,shape=GeminiTokens.FieldShape)
        if (localHost && entry.isNotBlank() && !entry.contains("/join/")) {
            if(discovered.isNotBlank()) TextButton({url=discovered}) {Text("发现服务 · "+discovered)}
            OutlinedTextField(url,{url=it.trim()},Modifier.fillMaxWidth(),label={Text("加入地址 http://主机:8787")},singleLine=true,shape=GeminiTokens.FieldShape)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton({runCatching {camera.launch(capture)}.onFailure {room.status="请从图库选择二维码"}}) {Text("扫码")}
            TextButton({scan.launch("image/*")}) {Text("图库")}
            Spacer(Modifier.weight(1f))
            FilledTonalButton({
                val parts=entry.split("/join/",limit=2)
                val code=parts.last().substringBefore('#')
                if(!Regex("[0-9]{6}").matches(code)) room.status="请输入六位房间码"
                else room.start(if(parts.size==2) parts.first() else url,code,name,entry.substringAfter("&key=",""))
            }) {Text("加入并新建副本")}
        }
        }
    } else if (room.hosting && !room.running) {
        Text("正在启动本机协作服务…")
        TextButton({ room.stop() }) { Text("取消") }
    } else {
        GeminiSectionCard {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("房间 "+room.code+" · "+room.members.size+" 人",Modifier.weight(1f))
            TextButton({room.stop()}) {Text("退出房间")}
        }
        if (room.hosting) HostPowerAdvice()
        if(room.status!="已连接") TextButton({ room.reconnect() }) { Text("重新同步") }
        if(room.link.isNotBlank()) {
            val qr=remember(room.link) {
                val m=QRCodeWriter().encode(room.link,BarcodeFormat.QR_CODE,420,420)
                Bitmap.createBitmap(IntArray(420*420) { if(m[it%420,it/420]) -16777216 else -1 },
                    420,420,Bitmap.Config.ARGB_8888).asImageBitmap()
            }
            Surface(shape=GeminiTokens.FieldShape,color=Color.White) {
                Image(qr,"房间二维码",Modifier.fillMaxWidth().height(199.dp).padding(12.dp))
            }
            SelectionContainer {Text(room.link,style=MaterialTheme.typography.bodySmall)}
        }
        GeminiSwitchRow("允许编辑",room.edit,{room.policy(it,room.follow)},enabled=room.host)
        GeminiSwitchRow("跟随翻页",room.follow,{room.policy(room.edit,it)},enabled=room.host)
        GeminiSwitchRow("跟随缩放视角",room.followViewport,{room.policy(room.edit,room.follow,it)},enabled=room.host)
        room.members.forEach { (id,label)->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(label,Modifier.weight(1f))
                if(room.host&&!label.endsWith("HOST")) TextButton({room.policy(room.edit,room.follow,kick=id)}) {Text("移出",color=MaterialTheme.colorScheme.error)}
            }
        }
        }
    }
    if(room.status.isNotEmpty()) GeminiStatusDot(room.status, when {
        room.status == "已连接" -> GeminiTokens.StatusGreen
        room.status.contains("失败") || room.status.contains("无法") || room.status.contains("错误") -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    })
}

@Composable
private fun HostPowerAdvice() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val power = remember(ctx) { ctx.getSystemService(PowerManager::class.java) }
    var unrestricted by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(ctx.packageName)) }
    DisposableEffect(owner, ctx) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME)
                unrestricted = power.isIgnoringBatteryOptimizations(ctx.packageName)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (unrestricted) {
        Text("已允许后台无限制运行 · 建议锁屏前保持屏幕常亮或息屏不断网", style = MaterialTheme.typography.bodySmall)
    } else {
        Text("本机建房建议保持应用在前台运行，锁屏或切后台可能被系统省电策略断开。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        FilledTonalButton(onClick = {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.recoverCatching {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", ctx.packageName, null)))
            }.onFailure { Toast.makeText(ctx, "请在系统设置中打开 MathBoard 的电池选项", Toast.LENGTH_LONG).show() }
        }) { Text("去关闭省电限制") }
    }
}
