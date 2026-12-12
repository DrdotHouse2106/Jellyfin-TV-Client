package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class CrashGuardTests : FunSpec({
	test("Nur Abstürze in der ersten Minute zählen") {
		CrashGuard.isEarly(1_000, 1_000) shouldBe true
		CrashGuard.isEarly(1_000, 60_999) shouldBe true
		CrashGuard.isEarly(1_000, 61_000) shouldBe false
		CrashGuard.isEarly(1_000, 500) shouldBe false
	}

	test("Update-Prüfung erst nach dem zweiten Absturz und nicht bei Store-Installationen") {
		CrashGuard.shouldOffer(0, storeInstall = false) shouldBe false
		CrashGuard.shouldOffer(1, storeInstall = false) shouldBe false
		CrashGuard.shouldOffer(2, storeInstall = false) shouldBe true
		CrashGuard.shouldOffer(5, storeInstall = true) shouldBe false
	}
})
