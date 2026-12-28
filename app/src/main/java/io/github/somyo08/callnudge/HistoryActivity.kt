package io.github.somyo08.callnudge

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout

/** Placeholder until Recent activity is built. */
class HistoryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawEdgeToEdge()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(BackBar(this@HistoryActivity).apply { padForBars(top = true) })
        })
    }

    override fun onPause() { Motion.finishAll(); super.onPause() }
}
