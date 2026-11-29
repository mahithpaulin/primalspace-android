package com.mahithpaulin.primalspace

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale
import org.json.JSONObject

class CityActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var summary: TextView
    private lateinit var list: LinearLayout
    private lateinit var client: PrimalClient
    private var charterVersion: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_city)
        Ui.paintSystemBars(this, Color.rgb(15, 12, 8))
        summary = findViewById(R.id.city_summary)
        list = findViewById(R.id.city_list)
        client = PrimalClient(this, BuildConfig.PRIMAL_SERVER_URL, prefs)
        findViewById<Button>(R.id.city_refresh).setOnClickListener { refresh() }
        AppNavigation.bind(this, "CityActivity")
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        if (!prefs.isRegistered()) {
            summary.text = "Connect the device to join the city."
            clearList()
            return
        }
        summary.text = "Loading city…"
        Thread {
            try {
                val citizenship = client.citizenship().optJSONObject("citizenship") ?: JSONObject()
                val benefits = client.benefits()
                val neighbourhood = client.neighbourhood(30)
                val districts = client.districts()
                runOnUiThread { render(citizenship, benefits, neighbourhood, districts) }
            } catch (error: Exception) {
                runOnUiThread {
                    summary.text = error.message ?: "Could not load the city."
                    clearList()
                }
            }
        }.start()
    }

    private fun render(
        citizenship: JSONObject,
        benefits: JSONObject,
        neighbourhood: JSONObject,
        districts: org.json.JSONArray,
    ) {
        val address = citizenship.optString("address")
        val state = citizenship.optString("state", "unknown")
        summary.text = if (address.isBlank()) {
            "Not a citizen yet · $state"
        } else {
            "$address · $state"
        }
        clearList()

        if (address.isBlank()) {
            addHeading("Charter")
            addCharter()
            return
        }

        addHeading("Citizen")
        addCard().apply {
            addView(text("Address $address", 15, Color.rgb(245, 238, 229), true))
            addView(
                text(
                    "units ${citizenship.optDouble("compute_units", 0.0)} · RAM ${citizenship.optInt("ram_mb")} MB · " +
                        "${citizenship.optInt("cores")} cores",
                    12,
                    Color.rgb(179, 155, 126),
                    false,
                ),
            )
            val balance = benefits.optDouble("balance", 0.0)
            addView(text(String.format(Locale.US, "Treasury %.3f CU", balance), 12, Color.rgb(255, 184, 107), false))
        }

        addHeading("City perks")
        val catalogue = benefits.optJSONArray("benefits") ?: org.json.JSONArray()
        val owned = mutableSetOf<String>()
        val redeemed = benefits.optJSONArray("redeemed") ?: org.json.JSONArray()
        for (index in 0 until redeemed.length()) {
            owned.add(redeemed.getJSONObject(index).optString("id"))
        }
        if (catalogue.length() == 0) {
            addEmpty("No perks published yet.")
        }
        for (index in 0 until catalogue.length()) {
            val perk = catalogue.getJSONObject(index)
            val id = perk.optString("id")
            val cost = perk.optDouble("cost", 0.0)
            val card = addCard()
            card.addView(text(perk.optString("label"), 14, Color.rgb(245, 238, 229), true))
            card.addView(text(perk.optString("description"), 12, Color.rgb(133, 116, 94), false))
            val action = Button(this).apply {
                text = if (owned.contains(id)) "Owned" else String.format(Locale.US, "Redeem %.1f CU", cost)
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.rgb(255, 184, 107))
                setOnClickListener { redeem(id) }
                isEnabled = !owned.contains(id)
            }
            card.addView(action)
        }

        addHeading("Neighbourhood")
        val citizens = neighbourhood.optJSONArray("citizens") ?: org.json.JSONArray()
        if (citizens.length() == 0) {
            addEmpty("No other citizens nearby yet.")
        }
        for (index in 0 until citizens.length()) {
            val citizen = citizens.getJSONObject(index)
            val card = addCard()
            card.addView(text(citizen.optString("address", "unassigned"), 14, Color.rgb(245, 238, 229), true))
            card.addView(
                text(
                    "${citizen.optString("name")} · ${citizen.optInt("connections")} connection(s) · " +
                        String.format(Locale.US, "%.3f CU", citizen.optDouble("balance", 0.0)),
                    12,
                    Color.rgb(133, 116, 94),
                    false,
                ),
            )
        }

        addHeading("Districts")
        addDistrictCreator()
        if (districts.length() == 0) {
            addEmpty("No districts yet.")
        }
        for (index in 0 until districts.length()) {
            val district = districts.getJSONObject(index)
            val card = addCard()
            card.addView(text(district.optString("name"), 14, Color.rgb(245, 238, 229), true))
            card.addView(
                text(
                    "${district.optString("kind")} · ${district.optInt("member_count")} member(s) · " +
                        "${district.optInt("post_count")} post(s)",
                    12,
                    Color.rgb(133, 116, 94),
                    false,
                ),
            )
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                Button(this).apply {
                    text = "Join"
                    isAllCaps = false
                    textSize = 12f
                    setTextColor(Color.rgb(255, 184, 107))
                    setOnClickListener { districtAction("join", district.optString("id"), null, null, null) }
                },
            )
            row.addView(
                Button(this).apply {
                    text = "Post"
                    isAllCaps = false
                    textSize = 12f
                    setTextColor(Color.rgb(255, 184, 107))
                    setOnClickListener { districtAction("post", district.optString("id"), null, "Note", "Posted from the phone.") }
                },
            )
            card.addView(row)
        }
    }

    private fun addCharter() {
        val card = addCard()
        val body = TextView(this).apply {
            text = "Loading charter…"
            textSize = 12f
            setTextColor(Color.rgb(133, 116, 94))
        }
        card.addView(body)
        card.addView(
            Button(this).apply {
                text = "Accept charter and apply"
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.rgb(255, 184, 107))
                setOnClickListener { applyCitizenship() }
            },
        )
        Thread {
            try {
                val charter = client.charter()
                charterVersion = charter.optString("version")
                val sections = charter.optJSONArray("sections") ?: org.json.JSONArray()
                val rendered = StringBuilder()
                for (index in 0 until sections.length()) {
                    val section = sections.getJSONObject(index)
                    rendered.append(section.optString("title")).append('\n')
                    rendered.append(section.optString("body")).append('\n')
                }
                runOnUiThread { body.text = rendered.toString().trim() }
            } catch (error: Exception) {
                runOnUiThread { body.text = error.message ?: "Charter unavailable." }
            }
        }.start()
    }

    private fun applyCitizenship() {
        if (charterVersion.isBlank()) {
            charterVersion = "1.0.0"
        }
        Thread {
            try {
                client.applyCitizenship(charterVersion)
                runOnUiThread { refresh() }
            } catch (error: Exception) {
                runOnUiThread { summary.text = error.message ?: "Could not apply for citizenship." }
            }
        }.start()
    }

    private fun redeem(benefitId: String) {
        Thread {
            try {
                client.redeemBenefit(benefitId)
                runOnUiThread { refresh() }
            } catch (error: Exception) {
                runOnUiThread { summary.text = error.message ?: "Could not redeem that perk." }
            }
        }.start()
    }

    private fun districtAction(action: String, districtId: String?, name: String?, title: String?, body: String?) {
        Thread {
            try {
                client.districtAction(action, districtId, name, title, body)
                runOnUiThread { refresh() }
            } catch (error: Exception) {
                runOnUiThread { summary.text = error.message ?: "District action failed." }
            }
        }.start()
    }

    private fun addDistrictCreator() {
        val card = addCard()
        val input = EditText(this).apply {
            hint = "New district name"
            textSize = 13f
            setTextColor(Color.rgb(245, 238, 229))
        }
        card.addView(input)
        card.addView(
            Button(this).apply {
                text = "Found district"
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.rgb(255, 184, 107))
                setOnClickListener {
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) districtAction("create", null, name, null, null)
                }
            },
        )
    }

    private fun addCard(): LinearLayout {
        val view = LinearLayout(this)
        view.orientation = LinearLayout.VERTICAL
        view.setPadding(16, 14, 16, 14)
        val margin = (10 * resources.displayMetrics.density).toInt()
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = margin
        view.layoutParams = params
        view.background = GradientDrawable().apply {
            setColor(Color.rgb(26, 23, 18))
            cornerRadius = 14f
            setStroke(1, Color.rgb(58, 48, 37))
        }
        list.addView(view)
        return view
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean): TextView {
        return TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, 5)
        }
    }

    private fun addHeading(value: String) {
        list.addView(
            text(value, 12, Color.rgb(255, 184, 107), true).apply {
                setPadding(0, 16, 0, 2)
            },
        )
    }

    private fun addEmpty(value: String) {
        list.addView(
            text(value, 13, Color.rgb(133, 116, 94), false).apply {
                setPadding(0, 18, 0, 18)
            },
        )
    }

    private fun clearList() {
        list.removeAllViews()
    }
}
