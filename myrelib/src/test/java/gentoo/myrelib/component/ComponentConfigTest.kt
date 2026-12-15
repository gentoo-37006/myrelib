package gentoo.myrelib.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private object ConfigurableProperties {
    val component: MotionController get() = error("Configuration must not read the property")
}

private class MutableComponentConfig : ComponentConfig() {
    var disabled = false

    override fun componentBindings() = bind(
        ConfigurableProperties::component to disabled
    )
}

class ComponentConfigTest {
    @Test
    fun `each instance captures the current bindings`() {
        val config = MutableComponentConfig()
        val enabledSnapshot = config.instance()

        config.disabled = true
        val disabledSnapshot = config.instance()

        assertFalse(enabledSnapshot.isDisabled(MotionController::class))
        assertTrue(disabledSnapshot.isDisabled(MotionController::class))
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
