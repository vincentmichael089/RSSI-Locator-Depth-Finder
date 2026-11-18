package io.github.vincentmichael089.rssidepth.demo

/** Debug variant: demo mode is available. */
object DemoHookFactory {
    fun create(): DemoHook = DebugDemoHook()
}
