package dev.mufasaxz.freefall.lsposed

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam

/**
 * LSPosed entry point. The module only runs inside system_server, where it gives Blu the two
 * capabilities the app cannot ask for itself: keeping Freefall's screen assistance enabled,
 * and reporting the system's accessibility state back to the app.
 */
class FreefallXposed : XposedModule() {
    private var remote: SharedPreferences? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        if (!param.isSystemServer) {
            detach()
            return
        }
        remote = runCatching { getRemotePreferences(LsposedBridge.PREFS_GROUP) }.getOrNull()
        log(android.util.Log.INFO, TAG, "Loaded in system_server api=$apiVersion framework=$frameworkName")
    }

    override fun onSystemServerStarting(param: SystemServerStartingParam) {
        val installed = runCatching {
            val systemServer = loadClass(param.classLoader, "com.android.server.SystemServer")
            val timings = loadClassOrNull(
                param.classLoader,
                "com.android.server.utils.TimingsTraceAndSlog",
            ) ?: loadClassOrNull(
                param.classLoader,
                "android.util.TimingsTraceAndSlog",
            )
            val target = if (systemServer != null && timings != null) {
                findMethod(systemServer, "startOtherServices", timings)
            } else {
                null
            }
            if (target == null) {
                log(android.util.Log.WARN, TAG, "SystemServer.startOtherServices not found")
                return@runCatching false
            }
            hook(target)
                .setPriority(100)
                .setId("freefall.system.accessibility-guard")
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        val context = resolveSystemContext(chain.getThisObject(), param.classLoader)
                            ?: return@runCatching
                        val handler = resolveBackgroundHandler(param.classLoader)
                            ?: Handler(android.os.Looper.getMainLooper())
                        AccessibilityGuard(context, handler, remote, this@FreefallXposed).start()
                    }.onFailure { error ->
                        log(android.util.Log.WARN, TAG, "Guard start failed ${error.javaClass.simpleName}")
                    }
                    result
                }
            true
        }.getOrElse { error ->
            log(android.util.Log.ERROR, TAG, "Install failed ${error.javaClass.simpleName}")
            false
        }
        log(
            android.util.Log.INFO,
            TAG,
            if (installed) "Accessibility guard hook installed" else "Accessibility guard hook not installed",
        )
    }

    private fun resolveSystemContext(owner: Any?, classLoader: ClassLoader): Context? {
        runCatching {
            val field = owner?.javaClass?.getDeclaredField("mSystemContext")
            field?.isAccessible = true
            (field?.get(owner) as? Context)?.let { return it }
        }
        return runCatching {
            val activityThread = Class.forName("android.app.ActivityThread", false, classLoader)
            val current = activityThread.getDeclaredMethod("currentActivityThread")
                .apply { isAccessible = true }
                .invoke(null)
            val method = activityThread.getDeclaredMethod("getSystemContext")
                .apply { isAccessible = true }
            method.invoke(current) as? Context
        }.getOrNull()
    }

    private fun resolveBackgroundHandler(classLoader: ClassLoader): Handler? =
        runCatching {
            val backgroundThread = loadClassOrNull(
                classLoader,
                "com.android.internal.os.BackgroundThread",
            ) ?: return@runCatching null
            val getHandler = findMethod(backgroundThread, "getHandler") ?: return@runCatching null
            getHandler.invoke(null) as? Handler
        }.getOrNull()

    private fun loadClass(classLoader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, classLoader) }.getOrNull()

    private fun loadClassOrNull(classLoader: ClassLoader, name: String): Class<*>? =
        loadClass(classLoader, name)

    private fun findMethod(type: Class<*>, name: String, vararg parameters: Class<*>): java.lang.reflect.Method? {
        var current: Class<*>? = type
        while (current != null) {
            runCatching {
                current!!.getDeclaredMethod(name, *parameters).apply { isAccessible = true }
            }.getOrNull()?.let { return it }
            current = current.superclass
        }
        return null
    }

    private companion object {
        const val TAG = "FreefallXposed"
    }
}
