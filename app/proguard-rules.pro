-dontwarn org.commonmark.ext.gfm.strikethrough.Strikethrough

# Jellyfin-TV-Client: MkvNestedSeekHead setzt dieses Feld per Reflexion (MKV mit zweitem SeekHead spulbar machen)
-keepclassmembers class androidx.media3.extractor.mkv.MatroskaExtractor { long cuesContentPosition; }

# Jellyfin-TV-Client: Amazon Appstore SDK (In-App-Kauf) – Vorgabe von Amazon, nichts unter com.amazon verschleiern
-dontwarn com.amazon.**
-keep class com.amazon.** {*;}
-keepattributes *Annotation*
