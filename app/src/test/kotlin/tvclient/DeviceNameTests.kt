package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class DeviceNameTests : FunSpec({
	test("Name wird bereinigt") {
		DeviceName.clean("  Werkstatt   Ecke \n") shouldBe "Werkstatt Ecke"
		DeviceName.clean("Küche") shouldBe "Küche"
	}

	test("Leer bedeutet kein eigener Name") {
		DeviceName.clean(null) shouldBe null
		DeviceName.clean("") shouldBe null
		DeviceName.clean(" \t ") shouldBe null
	}

	test("Zu lange Namen werden gekürzt") {
		DeviceName.clean("x".repeat(100))?.length shouldBe DeviceName.MAX_LENGTH
	}
})
