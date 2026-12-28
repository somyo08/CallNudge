package io.github.somyo08.callnudge

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.concurrent.thread

/** A searchable list of contacts to tick. Chosen people come first; each tick is saved at once. */
class PeopleActivity : Activity() {
    private var everyone = emptyList<Person>()
    private var shown = emptyList<Person>()
    private val chosen = linkedMapOf<String, Person>()
    private lateinit var search: EditText
    private lateinit var empty: TextView
    private lateinit var adapter: ArrayAdapter<Person>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        Prefs.people(this).forEach { chosen[it.key] = it }
        search = EditText(this).apply { hint = "Search contacts"; isSingleLine = true }
        empty = TextView(this).apply { text = "Loading contacts…"; textSize = 16f }
        adapter = object : ArrayAdapter<Person>(this, android.R.layout.simple_list_item_multiple_choice) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as CheckedTextView).apply {
                    val person = getItem(position)!!
                    text = person.name
                    isChecked = person.key in chosen
                }
        }
        val list = ListView(this).apply {
            adapter = this@PeopleActivity.adapter
            setOnItemClickListener { _, _, position, _ -> toggle(shown[position]) }
        }
        val pad = (16 * resources.displayMetrics.density).toInt()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(search); addView(empty)
            addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(pad + bars.left, bars.top, pad + bars.right, bars.bottom)
                insets
            }
        })
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = show()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
        thread {
            val found = runCatching { People.all(applicationContext) }.getOrDefault(emptyList())
            runOnUiThread { if (!isDestroyed) loaded(found) }
        }
    }

    private fun loaded(found: List<Person>) {
        // Someone deleted from contacts stays listed, so they can still be unticked.
        val gone = chosen.values.filter { p -> found.none { it.key == p.key } }
        val (first, rest) = (gone + found).partition { it.key in chosen }
        everyone = first + rest
        show()
    }

    private fun show() {
        val words = search.text.toString().trim()
        shown = everyone.filter { p -> p.name.contains(words, ignoreCase = true) || p.numbers.any { words in it } }
        adapter.clear(); adapter.addAll(shown)
        empty.text = "No contacts found"
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun toggle(person: Person) {
        if (chosen.remove(person.key) == null) chosen[person.key] = person
        Prefs.setPeople(this, chosen.values.toList())
        adapter.notifyDataSetChanged()
    }

    override fun onNavigateUp(): Boolean { finish(); return true }
}
