package io.github.vincentmichael089.rssidepth.demo

/** Release variant: no demo mode at all. */
object DemoHookFactory {
    fun create(): DemoHook = NoDemoHook
}
