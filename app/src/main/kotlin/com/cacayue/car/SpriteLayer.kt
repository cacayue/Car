package com.cacayue.car

import android.content.pm.PackageManager
import androidx.compose.ui.platform.LocalContext
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import java.util.concurrent.Executors

private object NativeGarden {
    external fun create(surface:Surface):Long
    external fun render(handle:Long,instances:FloatArray):Boolean
    external fun close(handle:Long)
}

internal fun interface Sprites {
    fun put(center:Offset, width:Float, height:Float, color:Color, radius:Float)
}

// One immutable submission per presented scene. Keep the UI thread out of acquire/present.
private class Batch(private val area:Rect):Sprites {
    private var values=FloatArray(1024)
    private var count=0
    override fun put(center:Offset,width:Float,height:Float,color:Color,radius:Float) {
        if(count+10>values.size) values=values.copyOf(values.size*2)
        values[count++]=center.x/area.width
        values[count++]=center.y/area.height
        values[count++]=width/(2*area.width)
        values[count++]=height/(2*area.height)
        values[count++]=color.red
        values[count++]=color.green
        values[count++]=color.blue
        values[count++]=color.alpha
        values[count++]=radius
        values[count++]=0f
    }
    fun finish()=values.copyOf(count)
}

@Composable
internal fun SpriteLayer(area:Rect,scene:Sprites.()->Unit) {
    val packages = LocalContext.current.packageManager
    var native by remember(packages) {
        mutableStateOf(packages.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x00401000) && try {
            System.loadLibrary("garden")
            true
        } catch(e:UnsatisfiedLinkError) {
            Log.w("GardenVK","使用 Canvas",e)
            false
        })
    }
    if(!native) {
        Canvas(Modifier.fillMaxSize()) {
            val sink=Sprites { at,w,h,c,r ->
                drawRoundRect(c,at-Offset(w/2,h/2),Size(w,h),CornerRadius(w*r/2,h*r/2))
            }
            sink.scene()
        }
        return
    }
    val current by rememberUpdatedState(scene)
    var surface by remember { mutableStateOf<Surface?>(null) }
    val worker=remember { Executors.newSingleThreadExecutor().asCoroutineDispatcher() }
    DisposableEffect(worker) { onDispose { worker.close() } }
    AndroidView(modifier=Modifier.fillMaxSize(),factory={ context ->
        TextureView(context).apply {
            isOpaque=false
            surfaceTextureListener=object:TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(t:SurfaceTexture,w:Int,h:Int) { surface=Surface(t) }
                override fun onSurfaceTextureSizeChanged(t:SurfaceTexture,w:Int,h:Int) {
                    surface?.release()
                    surface=Surface(t)
                }
                override fun onSurfaceTextureDestroyed(t:SurfaceTexture):Boolean {
                    surface?.release()
                    surface=null
                    return true
                }
                override fun onSurfaceTextureUpdated(t:SurfaceTexture) {}
            }
        }
    })
    val target=surface ?: return
    LaunchedEffect(target,area) {
        try {
            withContext(worker) {
                val handle=NativeGarden.create(target)
                check(handle!=0L) { "无法创建 Vulkan 窗口" }
                try {
                    Log.i("GardenVK","Vulkan 绘制已启动")
                    snapshotFlow { Batch(area).apply(current).finish() }.conflate().collect {
                        check(NativeGarden.render(handle,it)) { "无法呈现 Vulkan 帧" }
                    }
                } finally { NativeGarden.close(handle) }
            }
        } catch(e:IllegalStateException) {
            currentCoroutineContext().ensureActive()
            Log.w("GardenVK","切回 Canvas",e)
            native=false
        }
    }
}
