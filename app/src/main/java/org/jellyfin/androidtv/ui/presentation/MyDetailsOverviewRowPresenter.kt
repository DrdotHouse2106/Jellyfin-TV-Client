package org.jellyfin.androidtv.ui.presentation

import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.leanback.widget.RowPresenter
import org.jellyfin.androidtv.ui.DetailRowView
import org.jellyfin.androidtv.ui.itemdetail.MyDetailsOverviewRow
import org.jellyfin.androidtv.util.InfoLayoutHelper
import org.jellyfin.androidtv.util.MarkdownRenderer
import org.jellyfin.sdk.model.api.BaseItemKind

class MyDetailsOverviewRowPresenter(
	private val markdownRenderer: MarkdownRenderer,
) : RowPresenter() {
	class ViewHolder(
		private val detailRowView: DetailRowView,
		private val markdownRenderer: MarkdownRenderer,
	) : RowPresenter.ViewHolder(detailRowView) {
		private val binding get() = detailRowView.binding

		fun setItem(row: MyDetailsOverviewRow) {
			setTitle(row.item.name)

			InfoLayoutHelper.addInfoRow(view.context, row.item, row.item.mediaSources?.getOrNull(row.selectedMediaSourceIndex), binding.fdMainInfoRow, false)
			// Jellyfin-TV-Client: Begründung der Empfehlung („Weil du … geschaut hast“) vor den Genres
			val genres = org.jellyfin.androidtv.tvclient.RecommendationReasons.withGenres(row.item.id, row.item.genres?.joinToString(" / "))
			// Jellyfin-TV-Client: Kinomitschnitt vorne in der Zeile, orange
			binding.fdGenreRow.text = if (org.jellyfin.androidtv.tvclient.CamRelease.isCam(row.item)) {
				android.text.SpannableStringBuilder()
					.append(view.context.getString(org.jellyfin.androidtv.R.string.tvclient_cam_badge), android.text.style.ForegroundColorSpan(0xFFF08A24.toInt()), 0)
					.append(if (genres.isNullOrEmpty()) "" else " · ")
					.append(genres ?: "")
			} else genres
			binding.fdGenreRow.maxLines = 1
			binding.fdGenreRow.ellipsize = android.text.TextUtils.TruncateAt.END

			binding.infoTitle1.text = row.infoItem1?.label
			binding.infoValue1.text = row.infoItem1?.value

			binding.infoTitle2.text = row.infoItem2?.label
			binding.infoValue2.text = row.infoItem2?.value

			binding.infoTitle3.text = row.infoItem3?.label
			binding.infoValue3.text = row.infoItem3?.value

			binding.mainImage.load(row.imageDrawable, null, null, 1.0, 0)

			setSummary(row.summary)
			val streams = (row.item.mediaSources?.getOrNull(row.selectedMediaSourceIndex) ?: row.item.mediaSources?.firstOrNull())?.mediaStreams
			setLanguages(row.seriesLanguages ?: streams?.let { org.jellyfin.androidtv.tvclient.TitleLanguages.text(view.context, listOf(it)) })
			setSeriesNotes(row.newNote, row.nextNote)

			if (row.item.type == BaseItemKind.PERSON) {
				binding.fdSummaryText.maxLines = 9
				binding.fdGenreRow.isVisible = false
			}

			binding.fdButtonRow.removeAllViews()
			for (button in row.actions) {
				val parent = button.parent
				if (parent is ViewGroup) parent.removeView(button)

				binding.fdButtonRow.addView(button)
			}
		}

		/** Jellyfin-TV-Client: „Ton: Deutsch, Englisch“ und „Untertitel: Deutsch“ unter der Beschreibung. */
		fun setLanguages(text: String?) {
			binding.fdLanguages.text = text
			binding.fdLanguages.isVisible = !text.isNullOrEmpty()
		}

		/** Jellyfin-TV-Client: grüner Kasten „Neu: S02E05“, blauer mit der nächsten Folge – wie im Web. */
		fun setSeriesNotes(newNote: String?, nextNote: String?) {
			fun box(fill: Int, stroke: Int) = android.graphics.drawable.GradientDrawable().apply {
				cornerRadius = 6 * view.resources.displayMetrics.density
				setColor(fill)
				setStroke((2 * view.resources.displayMetrics.density).toInt(), stroke)
			}
			binding.fdNewNote.text = newNote
			binding.fdNewNote.isVisible = !newNote.isNullOrBlank()
			binding.fdNewNote.background = box(0x2E46D369, 0xFF46D369.toInt())
			binding.fdNextNote.text = nextNote
			binding.fdNextNote.isVisible = !nextNote.isNullOrBlank()
			binding.fdNextNote.background = box(0x2E2E96E0, 0xFF2E96E0.toInt())
			binding.fdSeriesNotes.isVisible = binding.fdNewNote.isVisible || binding.fdNextNote.isVisible
		}

		fun setTitle(title: String?) {
			binding.fdTitle.text = title
		}

		fun setSummary(summary: String?) {
			binding.fdSummaryText.text = summary?.let { markdownRenderer.toMarkdownSpanned(it) }
		}

		fun setInfoValue1(text: String?) {
			binding.infoValue1.text = text
		}

		fun setInfoValue3(text: String?) {
			binding.infoValue3.text = text
		}
	}

	var viewHolder: ViewHolder? = null
		private set

	init {
		syncActivatePolicy = SYNC_ACTIVATED_CUSTOM
	}

	override fun createRowViewHolder(parent: ViewGroup): ViewHolder {
		val view = DetailRowView(parent.context)
		viewHolder = ViewHolder(view, markdownRenderer)
		return viewHolder!!
	}

	override fun onBindRowViewHolder(viewHolder: RowPresenter.ViewHolder, item: Any) {
		super.onBindRowViewHolder(viewHolder, item)
		if (item !is MyDetailsOverviewRow) return
		if (viewHolder !is ViewHolder) return

		viewHolder.setItem(item)
	}

	override fun onSelectLevelChanged(holder: RowPresenter.ViewHolder) = Unit
}
