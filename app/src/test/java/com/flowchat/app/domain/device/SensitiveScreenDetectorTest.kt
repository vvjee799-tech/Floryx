package com.flowchat.app.domain.device

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveScreenDetectorTest {
    @Test
    fun detectsPasswordFieldsWithoutRetainingTheirContents() {
        val elements = listOf(
            element(text = "123456", editable = true, password = true)
        )

        val result = SensitiveScreenDetector.detect("com.example.app", "Login", elements)

        assertTrue(result.sensitive)
        assertTrue(result.reason == "password_field")
    }

    @Test
    fun searchTextAndUnrelatedResourceNamesDoNotLookLikeCredentialInputs() {
        val examples = listOf(
            element(text = "ping", hint = "Ping test", resourceId = "com.v2ray.ang:id/ping_input"),
            element(text = "pinduoduo", resourceId = "com.v2ray.ang:id/pinduoduoSearch"),
            element(text = "shopping", hint = "Shopping", resourceId = "example:id/shoppingSearch"),
            element(text = "PIN CVV", hint = "Search apps", resourceId = "example.pin:id/search")
        )
        examples.forEach { search ->
            assertFalse(SensitiveScreenDetector.detect("com.v2ray.ang", "PerAppProxyActivity", listOf(search)).sensitive)
        }
    }

    @Test
    fun credentialLabelsStillBlockAnUnfocusedFieldEvenWhenItHasAValue() {
        val examples = listOf(
            element(text = "1234", hint = "请输入PIN码"),
            element(text = "1234", resourceId = "example:id/enterPinCode"),
            element(resourceId = "example:id/pin_input"),
            element(text = "123", contentDescription = "Card CVV"),
            element(resourceId = "example:id/cardCVV2Input"),
            element(hint = "支付密码"),
            element(hint = "验证码"),
            element(hint = "银行卡号")
        )
        examples.forEach { credential ->
            assertEquals("sensitive_input", SensitiveScreenDetector.detect("com.example.app", "Form", listOf(credential)).reason)
        }
        assertEquals("sensitive_activity", SensitiveScreenDetector.detect("com.example.app", "CheckoutActivity", emptyList()).reason)
    }

    @Test
    fun detectsPaymentPackagesAndAllowsOrdinarySettingsPages() {
        assertTrue(
            SensitiveScreenDetector.detect("com.example.wallet", "Checkout", emptyList()).sensitive
        )
        assertFalse(
            SensitiveScreenDetector.detect(
                "com.android.settings",
                "Settings",
                listOf(element(text = "Password and security", editable = false, password = false))
            ).sensitive
        )
    }

    private fun element(
        text: String? = null,
        editable: Boolean = true,
        password: Boolean = false,
        hint: String? = null,
        contentDescription: String? = null,
        resourceId: String? = null
    ) = DeviceUiElement(
        index = 0,
        className = "android.widget.EditText",
        text = text,
        contentDescription = contentDescription,
        resourceId = resourceId,
        bounds = DeviceBounds(0, 0, 100, 100),
        clickable = true,
        editable = editable,
        scrollable = false,
        enabled = true,
        password = password,
        hint = hint
    )
}
