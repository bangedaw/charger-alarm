package dev.chargeralarm.ui

import dev.chargeralarm.ui.VendorSettings.screensFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VendorSettingsTest {
    private fun assertSameScreens(brand: String, vararg others: String) {
        assertTrue(brand, screensFor(brand).isNotEmpty())
        for (other in others) assertEquals(other, screensFor(brand), screensFor(other))
    }

    @Test
    fun brandNameIsCaseInsensitive() = assertSameScreens("Xiaomi", "xiaomi", "XIAOMI")

    @Test
    fun subBrandsShareScreens() {
        assertSameScreens("Xiaomi", "Redmi", "POCO")
        assertSameScreens("OPPO", "realme", "OnePlus")
        assertSameScreens("HUAWEI", "HONOR")
        assertSameScreens("INFINIX", "TECNO", "itel", "INFINIX MOBILITY LIMITED")
    }

    @Test
    fun knownBrandsHaveScreens() {
        for (brand in listOf("vivo", "samsung", "asus")) assertTrue(brand, screensFor(brand).isNotEmpty())
    }

    @Test
    fun otherBrandsHaveNone() {
        for (brand in listOf("Google", "Nokia", "")) assertEquals(emptyList<VendorScreen>(), screensFor(brand))
    }
}
