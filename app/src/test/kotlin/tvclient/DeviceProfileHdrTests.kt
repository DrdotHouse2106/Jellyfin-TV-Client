package org.jellyfin.androidtv.tvclient

import android.util.Size
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContainAnyOf
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.util.profile.MediaCodecCapabilitiesTest
import org.jellyfin.androidtv.util.profile.createDeviceProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.ProfileConditionType
import org.jellyfin.sdk.model.api.ProfileConditionValue

/** Bildschirm-Prüfung (TvClientHdr) zusammen mit der HDR-Liste der offiziellen App (seit 0.20.3 erlaubte statt verbotene Arten). */
class DeviceProfileHdrTests : FunSpec({
	// Decoder kann alles, entscheidend ist damit nur der Bildschirm
	val size = mockk<Size> {
		every { width } returns 3840
		every { height } returns 2160
	}
	val decoder = mockk<MediaCodecCapabilitiesTest>(relaxed = true) {
		every { supportsHevc() } returns true
		every { supportsHevcMain10() } returns true
		every { supportsHevcDolbyVision() } returns true
		every { supportsHevcDolbyVisionEL() } returns true
		every { supportsHevcHDR10() } returns true
		every { supportsHevcHDR10Plus() } returns true
		every { getMaxResolution(any()) } returns size
	}

	fun profile(display: TvClientHdr.DisplayHdr, fmp4: Boolean = false) = createDeviceProfile(
		mediaTest = decoder,
		maxBitrate = 100_000_000,
		isAC3PrefEnabled = true,
		isEAC3PrefEnabled = true,
		isDTSPrefEnabled = true,
		isTrueHDPrefEnabled = true,
		downMixAudio = false,
		assDirectPlay = true,
		pgsDirectPlay = true,
		userAVCLevel = null,
		userHEVCLevel = null,
		forceEnabledHdr = emptySet(),
		forceDisabledHdr = emptySet(),
		fmp4TranscodingEnabled = fmp4,
		displayHdr = display,
	)

	fun DeviceProfile.hevcRanges(container: String?): List<String>? = codecProfiles
		.filter { it.type == CodecType.VIDEO && it.codec == "hevc" && it.container == container }
		.flatMap { it.conditions }
		.singleOrNull { it.property == ProfileConditionValue.VIDEO_RANGE_TYPE }
		?.also { it.condition shouldBe ProfileConditionType.EQUALS_ANY }
		?.value?.split('|', ',')

	test("Bildschirm ohne HDR: nur SDR, der Server wandelt HDR um") {
		val ranges = profile(TvClientHdr.NONE).hevcRanges(null)!!
		ranges shouldContainAll listOf("SDR")
		ranges shouldNotContainAnyOf listOf("HDR10", "HDR10Plus", "HLG", "DOVI", "DOVIWithHDR10", "DOVIWithHLG")
	}

	test("Bildschirm nur mit HDR10: Dolby Vision mit HDR10-Grundlage geht, reines Dolby Vision und HLG nicht") {
		val profile = profile(TvClientHdr.fromTypes(intArrayOf(2)))
		val ranges = profile.hevcRanges(null)!!
		ranges shouldContainAll listOf("SDR", "HDR10", "HDR10Plus", "DOVIWithHDR10")
		ranges shouldNotContainAnyOf listOf("DOVI", "HLG", "DOVIWithHLG")
		profile.hevcRanges("ts") shouldBe null
	}

	test("Bildschirm mit allem: Dolby Vision direkt, aber nicht in MPEG-TS") {
		val profile = profile(TvClientHdr.ALL)
		profile.hevcRanges(null)!! shouldContainAll listOf("SDR", "HDR10", "HLG", "DOVI", "DOVIWithHDR10")
		val ts = profile.hevcRanges("ts")!!
		ts shouldContainAll listOf("SDR", "HDR10", "HLG")
		ts shouldNotContainAnyOf listOf("DOVI", "DOVIWithHDR10", "DOVIWithHLG")
	}

	test("fMP4 nur, wenn eingeschaltet") {
		fun containers(fmp4: Boolean) = profile(TvClientHdr.ALL, fmp4).transcodingProfiles
			.filter { it.type == DlnaProfileType.VIDEO }.map { it.container }
		containers(false).contains("mp4") shouldBe false
		containers(true).contains("mp4") shouldBe true
	}
})
