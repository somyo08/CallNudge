package io.github.somyo08.callnudge

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout

/** Placeholder until About is built. */
class AboutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawEdgeToEdge()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(BackBar(this@AboutActivity).apply { padForBars(top = true) })
        })
    }

    override fun onPause() { Motion.finishAll(); super.onPause() }
}
