-dontwarn org.commonmark.ext.gfm.strikethrough.Strikethrough

# Jellyfin-TV-Client: MkvNestedSeekHead setzt dieses Feld per Reflexion (MKV mit zweitem SeekHead spulbar machen)
-keepclassmembers class androidx.media3.extractor.mkv.MatroskaExtractor { long cuesContentPosition; }
