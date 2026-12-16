package gentoo.myrelib.component

import kotlin.reflect.KClass
import kotlin.reflect.KProperty0

abstract class ComponentConfig(private val disabledByDefault: Boolean = false) {
    fun instance() = Instance(componentBindings().toMap(), disabledByDefault)

    protected abstract fun componentBindings(): Map<KClass<out Component>, Boolean>

    protected inline infix fun <reified T : Component> KProperty0<T>.to(enabled: Boolean) =
        T::class to enabled

    /** True enables a component, false disables it. Unbound components keep the configured default. */
    protected fun bind(
        vararg pairs: Pair<KClass<out Component>, Boolean>
    ): Map<KClass<out Component>, Boolean> = pairs.toMap()

    /** The immutable config instance for one opmode session. */
    data class Instance(
        val componentsEnabled: Map<KClass<out Component>, Boolean>,
        private val disabledByDefault: Boolean = false
    ) {
        fun isEnabled(type: KClass<out Component>): Boolean =
            componentsEnabled[type] ?: !disabledByDefault

        fun isDisabled(type: KClass<out Component>): Boolean = !isEnabled(type)
    }

    companion object {
        fun disableAll(): ComponentConfig = DisabledConfig

        fun enableAll(): ComponentConfig = EnabledConfig
    }
}

private object DisabledConfig : ComponentConfig(disabledByDefault = true) {
    override fun componentBindings() = bind()
}

private object EnabledConfig : ComponentConfig(disabledByDefault = false) {
    override fun componentBindings() = bind()
}
