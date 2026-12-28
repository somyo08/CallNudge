package io.github.somyo08.callnudge

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView

/** Draws About and Licences. */
object AboutScreens {
    fun about(activity: Activity, version: String, openSettings: () -> Unit, openLicences: () -> Unit) {
        val column = Page.column(activity)
        fun section(heading: Int, vararg texts: Int) {
            column.addView(Page.heading(activity, activity.getString(heading), top = 40, bottom = 12))
            texts.forEachIndexed { i, words ->
                column.addView(Page.inMargins(textView(activity, Type.BODY, activity.getString(words)), top = if (i == 0) 0 else 8))
            }
        }
        fun link(words: Int, open: () -> Unit) = column.addView(LinkRow(activity, open).apply { show(activity.getString(words)) })

        column.addView(Page.title(activity, activity.getString(R.string.about_title)))
        column.addView(Page.inMargins(textView(activity, Type.BODY_QUIET, activity.getString(R.string.about_version, version)), top = 8))
        section(R.string.about_limits, R.string.about_limits_sim, R.string.about_limits_delay, R.string.about_limits_answer)
        section(R.string.about_privacy, R.string.about_privacy_text)
        section(R.string.about_good_to_know, R.string.about_good_to_know_text)
        column.addView(View(activity), ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(24))
        link(R.string.about_app_settings, openSettings)
        link(R.string.licences, openLicences)
        column.setPadding(0, 0, 0, activity.dp(24))
        Page.show(activity, BackBar(activity), Page.scrolling(column))
    }

    fun licences(activity: Activity) {
        val parts = licenceParts(activity.assets.open("licences.txt").bufferedReader().use { it.readText() })
        Page.show(activity, BackBar(activity), ListView(activity).apply {
            id = android.R.id.list
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            clipToPadding = false
            defaultFocusHighlightEnabled = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            addHeaderView(unread(Page.title(activity, activity.getString(R.string.licences))), null, false)
            setPadding(0, 0, 0, activity.dp(24))
            adapter = LicenceAdapter(activity, parts)
            padForBars(bottom = true)
        })
    }

    /** In a frame that TalkBack skips: a row of a list that does nothing would be read as "disabled". */
    private fun unread(view: View) = FrameLayout(view.context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(view)
    }

    private class LicenceAdapter(private val activity: Activity, private val parts: List<LicencePart>) : BaseAdapter() {
        override fun getCount() = parts.size
        override fun getItem(position: Int) = parts[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (parts[position].heading) 1 else 0
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as FrameLayout? ?: unread(
                if (parts[position].heading) Page.heading(activity, "", top = 28, bottom = 0)
                else Page.inMargins(textView(activity, Type.BODY), top = 12))
            (row.getChildAt(0) as TextView).text = parts[position].words
            return row
        }
    }
}
