package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class LiveReconnectTests : FunSpec({
	test("Abriss nach langer Zeit verbindet sofort neu") {
		val reconnect = LiveReconnect()
		reconnect.next(0) shouldBe LiveReconnect.FIRST_WAIT_MS
		reconnect.next(3_600_000) shouldBe LiveReconnect.FIRST_WAIT_MS
	}

	test("Mehrere Abrisse kurz hintereinander warten länger und enden") {
		val reconnect = LiveReconnect()
		(0 until LiveReconnect.MAX_TRIES).map { reconnect.next(it * 1_000L) } shouldBe listOf(300L, 2_000L, 4_000L, 6_000L, 8_000L)
		reconnect.next(10_000) shouldBe -1L
		reconnect.next(10_000 + LiveReconnect.WINDOW_MS) shouldBe LiveReconnect.FIRST_WAIT_MS
	}
})
