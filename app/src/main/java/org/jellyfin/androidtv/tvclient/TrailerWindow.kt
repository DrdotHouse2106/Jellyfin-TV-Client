package org.jellyfin.androidtv.tvclient

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.Window
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.jellyfin.androidtv.R
import org.koin.androidx.viewmodel.ext.android.getViewModel
import timber.log.Timber

/**
 * Jellyfin-TV-Client: Trailer im Vollbild in der App statt in einer anderen App.
 * Lokale Trailer (auf dem Server) laufen über ExoPlayer, YouTube-Trailer über den offiziellen
 * YouTube-IFrame-Player. „Zurück“ schließt das Fenster. Lässt sich ein YouTube-Video nicht einbetten,
 * öffnet sich die YouTube-App direkt.
 */
object TrailerWindow {
	private const val READY_TIMEOUT_MS = 12_000L

	/** YouTube-ID aus einer Trailer-Adresse (watch?v=, youtu.be/, embed/). */
	fun youtubeKey(url: String?): String? {
		val uri = runCatching { Uri.parse(url ?: return null) }.getOrNull() ?: return null
		val host = uri.host.orEmpty()
		val key = when {
			host.endsWith("youtube.com") && uri.getQueryParameter("v") != null -> uri.getQueryParameter("v")
			host.endsWith("youtube.com") && uri.pathSegments.firstOrNull() in setOf("embed", "shorts") -> uri.pathSegments.getOrNull(1)
			host == "youtu.be" -> uri.pathSegments.firstOrNull()
			else -> null
		}
		return key?.takeIf { it.matches(YOUTUBE_KEY) }
	}

	/**
	 * Deutsche Untertitel nur bei fremdsprachigen Trailern. Nimmt die Sprache aus /LocalRecs/Discover
	 * („de“, „OmU“, „en“ …) oder die Kennzeichnung („EN“, „OmU“; keine = deutsch). Deutsch, OmU (meist
	 * eingebrannt) und Unbekanntes: keine Untertitel erzwingen.
	 */
	fun subtitlesFor(language: String?): Boolean {
		val lang = language?.trim()?.lowercase().orEmpty()
		return lang.isNotEmpty() && lang != "omu" && !isGermanLanguage(lang)
	}

	/** Läuft eine deutsche Tonspur? null, solange noch keine Tonspur gewählt ist oder die Sprache fehlt. */
	private fun germanAudio(tracks: androidx.media3.common.Tracks): Boolean? {
		val audio = tracks.groups.firstOrNull { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
		val language = (0 until audio.length).firstOrNull { audio.isTrackSelected(it) }?.let { audio.getTrackFormat(it).language }
			?: return null
		return isGermanLanguage(language)
	}

	/** „de“, „deu“, „ger“, „de-DE“ … */
	fun isGermanLanguage(language: String?): Boolean =
		language?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_') in setOf("de", "deu", "ger", "german", "deutsch")

	/** „Trailer ansehen (EN)“ bzw. „(OmU)“ wie im Web; deutsche oder unbekannte Trailer ohne Zusatz. */
	fun buttonLabel(text: String, language: String?): String {
		val lang = language?.trim().orEmpty()
		val tag = when {
			lang.equals("omu", true) -> "OmU"
			!subtitlesFor(lang) -> return text
			else -> lang.uppercase()
		}
		return "$text ($tag)"
	}

	/** Gültige YouTube-Video-Id (11 Zeichen). Alles andere kommt nie ins Player-HTML. */
	val YOUTUBE_KEY = Regex("[A-Za-z0-9_-]{11}")

	/**
	 * Solange ein Trailer im Fenster läuft: kein Bildschirmschoner der App darunter (sonst liefen zwei Trailer
	 * mit Ton gleichzeitig) und Bildschirm wach halten. Gibt die Freigabe für das Schließen zurück.
	 */
	private fun holdScreensaver(context: Context, dialog: Dialog): () -> Unit {
		dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
			.filterIsInstance<androidx.activity.ComponentActivity>().firstOrNull() ?: return {}
		return runCatching {
			// Dieselbe Instanz wie in MainActivity (an die Activity gebunden)
			val tracker = activity.getViewModel<org.jellyfin.androidtv.ui.InteractionTrackerViewModel>()
			tracker.addLifecycleLock(activity.lifecycle)
		}.onFailure { Timber.w(it, "Bildschirmschoner ließ sich nicht zurückhalten") }.getOrDefault({})
	}

	/** Vollbild-Fenster: „Trailer ansehen“ füllt immer den ganzen Bildschirm, „Zurück“ führt zurück. */
	private fun dialog(context: Context): Pair<Dialog, FrameLayout> {
		val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
		dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
		val container = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
		dialog.setContentView(container, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		dialog.window?.apply {
			setBackgroundDrawable(ColorDrawable(Color.BLACK))
			setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
			addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
		}
		return dialog to container
	}

	/** Lokalen Trailer (Stream-Adresse vom Jellyfin-Server) im Vollbild abspielen. */
	@OptIn(UnstableApi::class)
	fun showLocal(context: Context, url: String) {
		android.util.Log.i("Quallenkino", "Trailer-Fenster öffnet")
		val (dialog, container) = dialog(context)
		val player = ServerAuth.player(context, url).apply {
			setMediaItem(MediaItem.fromUri(url))
			// Selbst gestartet: volle Lautstärke, unabhängig von Ton und Absenkung der Vorschau
			volume = 1f
			playWhenReady = true
			prepare()
			// Untertitel nur, wenn der Trailer nicht deutsch ist – dann bevorzugt deutsche
			trackSelectionParameters = trackSelectionParameters.buildUpon().setPreferredTextLanguage("de").build()
			addListener(object : Player.Listener {
				override fun onPlaybackStateChanged(playbackState: Int) {
					if (playbackState == Player.STATE_ENDED) dialog.dismiss()
				}

				override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
					val german = germanAudio(tracks) ?: return
					val disabled = trackSelectionParameters.disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_TEXT)
					if (german != disabled) {
						trackSelectionParameters = trackSelectionParameters.buildUpon()
							.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, german).build()
					}
				}
			})
		}
		container.addView(PlayerView(context).apply {
			useController = false
			resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
			this.player = player
		}, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		val release = holdScreensaver(context, dialog)
		dialog.setOnDismissListener {
			player.release()
			release()
		}
		dialog.show()
	}

	/** YouTube-Trailer im Vollbild abspielen; ohne passende WebView direkt in der YouTube-App. */
	@SuppressLint("SetJavaScriptEnabled")
	fun showYoutube(context: Context, key: String, subtitles: Boolean = false) {
		android.util.Log.i("Quallenkino", "Trailer-Fenster öffnet")
		// Sehr alte WebViews (z. B. Fire TV Stick 1. Generation) können den Player nicht
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return openApp(context, key)

		val (dialog, container) = dialog(context)
		val handler = Handler(Looper.getMainLooper())
		var ready = false
		val webView = try {
			WebView(context)
		} catch (@Suppress("TooGenericExceptionCaught") err: Exception) {
			Timber.w(err, "WebView nicht verfügbar")
			return openApp(context, key)
		}

		fun fallback() {
			if (!dialog.isShowing) return
			dialog.dismiss()
			openApp(context, key)
		}

		webView.apply {
			setBackgroundColor(Color.BLACK)
			lockDown(this)
			webChromeClient = WebChromeClient()
			isFocusable = false
			addJavascriptInterface(object {
				@JavascriptInterface
				fun ready() = handler.post { ready = true }

				@JavascriptInterface
				fun ended() = handler.post { dialog.dismiss() }

				// 2 ungültig, 5 HTML5, 100 nicht gefunden, 101/150/152/153 nicht einbettbar
				@JavascriptInterface
				fun error(code: Int) = handler.post {
					Timber.w("YouTube-Player meldet Fehler %d", code)
					fallback()
				}
			}, "Quallenkino")
		}
		container.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

		val html = youtubeHtml(key, withSound = true, volume = 1f, subtitles = subtitles)
		webView.loadDataWithBaseURL("$ORIGIN/", html, "text/html", "UTF-8", null)

		// Kommt der Player nicht in Gang (z. B. ohne Internet), die YouTube-App versuchen
		handler.postDelayed({ if (!ready) fallback() }, READY_TIMEOUT_MS)

		val release = holdScreensaver(context, dialog)
		dialog.setOnDismissListener {
			handler.removeCallbacksAndMessages(null)
			webView.loadUrl("about:blank")
			webView.destroy()
			release()
		}
		dialog.show()
	}

	const val ORIGIN = "https://de.drdothouse.jellyfintv"

	/**
	 * Gemeinsame Einstellungen für die YouTube-WebViews: JavaScript für den offiziellen Player, aber kein
	 * Dateizugriff (auf API 24–29 ausdrücklich, dort ist die Vorgabe noch „an“), keine Inhalts-Anbieter und
	 * keine Navigation weg von der Player-Seite – Links (z. B. „Auf YouTube ansehen“) öffnen weder eine
	 * andere Seite in der WebView noch per ACTION_VIEW eine App.
	 */
	@SuppressLint("SetJavaScriptEnabled")
	fun lockDown(webView: WebView) = webView.apply {
		settings.javaScriptEnabled = true
		settings.domStorageEnabled = true
		settings.mediaPlaybackRequiresUserGesture = false
		settings.allowFileAccess = false
		settings.allowContentAccess = false
		@Suppress("DEPRECATION")
		settings.allowFileAccessFromFileURLs = false
		@Suppress("DEPRECATION")
		settings.allowUniversalAccessFromFileURLs = false
		settings.setSupportMultipleWindows(false)
		settings.javaScriptCanOpenWindowsAutomatically = false
		webViewClient = object : android.webkit.WebViewClient() {
			override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
				request.isForMainFrame && !isPlayerPage(request.url?.toString())
		}
	}

	/** Nur die eigene Player-Seite (geladen mit [ORIGIN]) und about:blank darf die Haupt-Seite sein. */
	fun isPlayerPage(url: String?): Boolean = url != null && (url == "about:blank" || url.startsWith("$ORIGIN/"))

	/**
	 * Seite mit dem offiziellen YouTube-IFrame-Player. Meldet über das JavaScript-Objekt „Quallenkino“
	 * ready(), ended() und error(code). Der Player wird nicht verdeckt oder beschnitten.
	 */
	fun youtubeHtml(key: String, withSound: Boolean, volume: Float = TrailerPreview.volume, subtitles: Boolean = false): String {
		if (!key.matches(YOUTUBE_KEY)) return "<!DOCTYPE html><html><body style=\"background:#000\"></body></html>"
		val percent = (volume.coerceIn(0f, 1f) * 100).toInt()
		val mute = if (withSound) "false" else "true"
		// Fremdsprache: deutsche Untertitel an; sonst keine erzwingen und eingeschaltete wieder ausblenden
		val captions = if (subtitles) "cc_load_policy: 1, cc_lang_pref: 'de', hl: 'de'," else "cc_load_policy: 0, hl: 'de',"
		val captionsOff = if (subtitles) "" else "try { e.target.unloadModule('captions'); e.target.unloadModule('cc'); } catch (x) {}"
		return """
			<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
			<style>html,body,#player{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}</style></head>
			<body><div id="player"></div>
			<script src="https://www.youtube.com/iframe_api"></script>
			<script>
			function onYouTubeIframeAPIReady() {
				new YT.Player('player', {
					width: '100%', height: '100%', videoId: '$key',
					playerVars: { autoplay: 1, controls: 0, rel: 0, playsinline: 1, iv_load_policy: 3, $captions origin: '$ORIGIN' },
					events: {
						onReady: function (e) { Quallenkino.ready(); e.target.setVolume($percent); if ($mute) e.target.mute(); else e.target.unMute(); e.target.playVideo(); $captionsOff },
						onStateChange: function (e) { if (e.data === 0) Quallenkino.ended(); if (e.data === 1) { $captionsOff } },
						onError: function (e) { Quallenkino.error(e.data); }
					}
				});
			}
			</script></body></html>
		""".trimIndent()
	}

	private fun openApp(context: Context, key: String) {
		try {
			context.startActivity(JellyfinLink.youtubeIntent(context, key))
		} catch (_: ActivityNotFoundException) {
			Toast.makeText(context, R.string.no_player_message, Toast.LENGTH_LONG).show()
		}
	}
}
