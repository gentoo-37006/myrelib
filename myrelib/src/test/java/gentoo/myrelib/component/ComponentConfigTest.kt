package gentoo.myrelib.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private object ConfigurableProperties {
    val component: MotionController get() = error("Configuration must not read the property")
}

private class MutableComponentConfig : ComponentConfig() {
    var enabled = true

    override fun componentBindings() = bind(
        ConfigurableProperties::component to enabled
    )
}

class ComponentConfigTest {
    @Test
    fun `each instance captures the current bindings`() {
        val config = MutableComponentConfig()
        val enabledSnapshot = config.instance()

        config.enabled = false
        val disabledSnapshot = config.instance()

        assertFalse(enabledSnapshot.isDisabled(MotionController::class))
        assertTrue(disabledSnapshot.isDisabled(MotionController::class))
    }

    @Test
    fun `class bindings use true for enabled and false for disabled`() {
        val config = object : ComponentConfig() {
            override fun componentBindings() = bind(ActionController::class to true, MotionController::class to false)
        }.instance()

        assertFalse(config.isDisabled(ActionController::class))
        assertTrue(config.isDisabled(MotionController::class))
    }

    @Test
    fun `disable all config disables unknown components`() {
        assertTrue(ComponentConfig.disableAll().instance().isDisabled(ActionController::class))
    }

    @Test
    fun `enable all config enables unknown components`() {
        assertFalse(ComponentConfig.enableAll().instance().isDisabled(ActionController::class))
    }
}
