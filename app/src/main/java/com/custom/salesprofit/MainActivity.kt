package com.custom.salesprofit

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*

data class SaleItem(
    val id: String = UUID.randomUUID().toString(),
    val time: String = "",
    val name: String,
    val buyPrice: Double,
    val sellPrice: Double
) {
    val profit: Double get() = sellPrice - buyPrice
}

data class ShiftRecord(
    val id: String = UUID.randomUUID().toString(),
    val date: String,
    val startTime: String = "",
    var rent: Double?,
    var isClosed: Boolean = false,
    val sales: MutableList<SaleItem> = mutableListOf()
) {
    val grossProfit: Double get() = sales.sumOf { it.profit }
    val netAfterRent: Double get() = grossProfit - (rent ?: 0.0)
    val sellerSalary: Double get() = if (netAfterRent > 0) netAfterRent * 0.60 else 0.0
    val ownerRemainder: Double get() = netAfterRent - sellerSalary
}

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("sales_profit_db", Context.MODE_PRIVATE) }
    private val shifts = mutableListOf<ShiftRecord>()
    private lateinit var currentShift: ShiftRecord

    private lateinit var shiftDateText: TextView
    private lateinit var shiftStatusBadge: TextView
    private lateinit var rentInput: EditText
    private lateinit var btnSaveRent: TextView
    private lateinit var rentWarningBanner: TextView

    private lateinit var nameInput: AutoCompleteTextView
    private lateinit var buyInput: EditText
    private lateinit var sellInput: EditText
    private lateinit var btnAddSale: TextView

    private lateinit var summaryGrossText: TextView
    private lateinit var summaryRentText: TextView
    private lateinit var summaryNetText: TextView
    private lateinit var summarySalaryText: TextView
    private lateinit var summaryRemainderText: TextView

    private lateinit var btnCloseShift: TextView
    private lateinit var closedActionsRow: LinearLayout
    private lateinit var salesListContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout

    private val moneyFormat by lazy {
        val symbols = DecimalFormatSymbols(Locale("ru", "RU")).apply {
            decimalSeparator = ','
            groupingSeparator = ' '
        }
        DecimalFormat("#,##0.00", symbols)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0D1117")
        window.navigationBarColor = Color.parseColor("#0D1117")

        loadData()
        buildUI()
        refreshAll()
    }
    private fun buildUI() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D1117"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }

        val titleText = TextView(this).apply {
            text = "Прибыль продаж"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F0F6FC"))
        }
        root.addView(titleText)

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(16))
        }
        shiftDateText = TextView(this).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#8B949E"))
        }
        shiftStatusBadge = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        statusRow.addView(shiftDateText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        statusRow.addView(shiftStatusBadge)
        root.addView(statusRow)

        val rentCard = createCard()
        rentCard.addView(createCardTitle("Аренда за смену"))

        val rentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        rentInput = createInputField("Сумма аренды, ₽", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        btnSaveRent = createButton("Сохранить", "#1F6FEB", Color.WHITE).apply {
            setPadding(dp(18), dp(13), dp(18), dp(13))
            setOnClickListener { saveRent() }
        }
        rentRow.addView(rentInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(10)
        })
        rentRow.addView(btnSaveRent)
        rentCard.addView(rentRow)
        root.addView(rentCard, marginBottom(14))

        val saleCard = createCard()
        saleCard.addView(createCardTitle("Новая продажа"))

        rentWarningBanner = TextView(this).apply {
            text = "⚠ Сначала введите и сохраните ежедневную аренду"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F0883E"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = createRoundedBg("#2A1B0E", 10f, "#9E6A03")
        }
        saleCard.addView(rentWarningBanner, marginBottom(12))

        nameInput = AutoCompleteTextView(this).apply {
            hint = "Наименование товара"
            textSize = 15f
            setTextColor(Color.parseColor("#F0F6FC"))
            setHintTextColor(Color.parseColor("#6E7681"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = createRoundedBg("#0D1117", 10f, "#30363D")
            threshold = 1
        }
        saleCard.addView(nameInput, marginBottom(10))

        val pricesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        buyInput = createInputField("Закуп, ₽", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        sellInput = createInputField("Продажа, ₽", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)

        pricesRow.addView(buyInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        pricesRow.addView(sellInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        saleCard.addView(pricesRow, marginBottom(12))

        btnAddSale = createButton("+ Добавить продажу", "#238636", Color.WHITE).apply {
            setOnClickListener { addSale() }
        }
        saleCard.addView(btnAddSale)
        root.addView(saleCard, marginBottom(14))

        val summaryCard = createCard()
        summaryCard.addView(createCardTitle("Итог смены"))

        summaryGrossText = addSummaryRow(summaryCard, "Прибыль продаж:", false)
        summaryRentText = addSummaryRow(summaryCard, "Аренда:", false)
        summaryNetText = addSummaryRow(summaryCard, "Итог после аренды:", false)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#30363D"))
        }
        summaryCard.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })

        summarySalaryText = addSummaryRow(summaryCard, "Зарплата продавца (60%):", true, "#58A6FF")
        summaryRemainderText = addSummaryRow(summaryCard, "Остаток после з/п:", true, "#3FB950")

        btnCloseShift = createButton("✓ Закрыть смену", "#238636", Color.WHITE).apply {
            setOnClickListener { toggleShiftClosed(true) }
        }
        summaryCard.addView(btnCloseShift, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        closedActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        val btnNewShift = createButton("+ Новая смена", "#238636", Color.WHITE).apply {
            textSize = 13f
            setOnClickListener { openNewShiftManually() }
        }
        val btnReopen = createButton("↺ Вернуть эту", "#9E6A03", Color.WHITE).apply {
            textSize = 13f
            setOnClickListener { toggleShiftClosed(false) }
        }
        closedActionsRow.addView(btnNewShift, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        closedActionsRow.addView(btnReopen, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        summaryCard.addView(closedActionsRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        val exportRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val btnTgShift = createButton("📸 Чек в Telegram", "#1F6FEB", Color.WHITE).apply {
            textSize = 13f
            setOnClickListener { shareShiftAsImage(currentShift) }
        }
        val btnExcelAll = createButton("📊 Журнал Excel", "#21262D", Color.parseColor("#C9D1D9")).apply {
            textSize = 13f
            background = createRoundedBg("#21262D", 10f, "#30363D")
            setOnClickListener { exportExcelAndShare(shifts, "journal_prodazh.csv") }
        }
        exportRow.addView(btnTgShift, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        exportRow.addView(btnExcelAll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        summaryCard.addView(exportRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        root.addView(summaryCard, marginBottom(14))

        val salesCard = createCard()
        salesCard.addView(createCardTitle("Продажи за смену"))
        salesListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        salesCard.addView(salesListContainer)
        root.addView(salesCard, marginBottom(14))

        val historyCard = createCard()
        val historyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val historyTitle = TextView(this).apply {
            text = "Журнал смен"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F0F6FC"))
        }
        val btnClearHistory = TextView(this).apply {
            text = "Очистить всё"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F85149"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = createRoundedBg("#21262D", 8f, "#30363D")
            setOnClickListener { confirmClearHistory() }
        }
        historyHeader.addView(historyTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        historyHeader.addView(btnClearHistory)
        historyCard.addView(historyHeader, marginBottom(12))

        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        historyCard.addView(historyContainer)
        root.addView(historyCard)

        scroll.addView(root)
        setContentView(scroll)
    }
    private fun saveRent() {
        if (currentShift.isClosed) {
            Toast.makeText(this, "Смена закрыта", Toast.LENGTH_SHORT).show()
            return
        }
        val valRent = rentInput.text.toString().replace(',', '.').toDoubleOrNull()
        if (valRent == null || valRent < 0) {
            Toast.makeText(this, "Введите корректную сумму аренды", Toast.LENGTH_SHORT).show()
            return
        }
        currentShift.rent = valRent
        prefs.edit().putFloat("last_rent", valRent.toFloat()).apply()
        saveData()
        refreshAll()
        Toast.makeText(this, "Аренда сохранена", Toast.LENGTH_SHORT).show()
    }

    private fun addSale() {
        if (currentShift.isClosed) {
            Toast.makeText(this, "Смена закрыта", Toast.LENGTH_SHORT).show()
            return
        }
        if (currentShift.rent == null) {
            Toast.makeText(this, "Сначала сохраните ежедневную аренду!", Toast.LENGTH_SHORT).show()
            return
        }
        val name = nameInput.text.toString().trim()
        val buy = buyInput.text.toString().replace(',', '.').toDoubleOrNull()
        val sell = sellInput.text.toString().replace(',', '.').toDoubleOrNull()

        if (name.isEmpty() || buy == null || sell == null) {
            Toast.makeText(this, "Заполните название, закуп и цену продажи", Toast.LENGTH_SHORT).show()
            return
        }

        val saleTime = getCurrentTime()
        currentShift.sales.add(0, SaleItem(time = saleTime, name = name, buyPrice = buy, sellPrice = sell))
        nameInput.setText("")
        buyInput.setText("")
        sellInput.setText("")
        nameInput.clearFocus()
        buyInput.clearFocus()
        sellInput.clearFocus()

        saveData()
        refreshAll()
    }

    private fun toggleShiftClosed(close: Boolean) {
        currentShift.isClosed = close
        saveData()
        refreshAll()
    }

    private fun openNewShiftManually() {
        val baseDate = getTodayDate()
        val sameDayCount = shifts.count { it.date.startsWith(baseDate) }
        val newTitleDate = if (sameDayCount == 0) baseDate else "$baseDate (смена ${sameDayCount + 1})"
        val defaultRent = if (prefs.contains("last_rent")) prefs.getFloat("last_rent", 0f).toDouble() else null

        currentShift = ShiftRecord(
            date = newTitleDate,
            startTime = getCurrentTime(),
            rent = defaultRent
        )
        shifts.add(0, currentShift)
        rentInput.setText(if (defaultRent != null) formatCleanNumber(defaultRent) else "")
        saveData()
        refreshAll()
        Toast.makeText(this, "Открыта новая смена", Toast.LENGTH_SHORT).show()
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("Очистить историю?")
            .setMessage("Все сохранённые смены и продажи будут удалены безвозвратно.")
            .setPositiveButton("Удалить") { _, _ ->
                shifts.clear()
                val today = getTodayDate()
                val savedRent = if (prefs.contains("last_rent")) prefs.getFloat("last_rent", 0f).toDouble() else null
                currentShift = ShiftRecord(date = today, startTime = getCurrentTime(), rent = savedRent)
                shifts.add(currentShift)
                rentInput.setText(if (savedRent != null) formatCleanNumber(savedRent) else "")
                saveData()
                refreshAll()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun refreshAll() {
        val startSuffix = if (currentShift.startTime.isNotEmpty()) " • старт в ${currentShift.startTime}" else ""
        shiftDateText.text = "Смена: ${currentShift.date}$startSuffix"

        if (currentShift.isClosed) {
            shiftStatusBadge.text = "ЗАКРЫТА"
            shiftStatusBadge.setTextColor(Color.parseColor("#F85149"))
            shiftStatusBadge.background = createRoundedBg("#301419", 8f, "#8E1519")
            btnCloseShift.visibility = View.GONE
            closedActionsRow.visibility = View.VISIBLE
            rentInput.isEnabled = false
            btnSaveRent.isEnabled = false
            nameInput.isEnabled = false
            buyInput.isEnabled = false
            sellInput.isEnabled = false
            btnAddSale.isEnabled = false
        } else {
            shiftStatusBadge.text = "ОТКРЫТА"
            shiftStatusBadge.setTextColor(Color.parseColor("#3FB950"))
            shiftStatusBadge.background = createRoundedBg("#122B1B", 8f, "#238636")
            btnCloseShift.visibility = View.VISIBLE
            closedActionsRow.visibility = View.GONE
            rentInput.isEnabled = true
            btnSaveRent.isEnabled = true
            nameInput.isEnabled = true
            buyInput.isEnabled = true
            sellInput.isEnabled = true
            btnAddSale.isEnabled = true
        }

        if (currentShift.rent != null) {
            if (rentInput.text.isEmpty()) {
                rentInput.setText(formatCleanNumber(currentShift.rent!!))
            }
            rentWarningBanner.visibility = View.GONE
        } else {
            rentWarningBanner.visibility = View.VISIBLE
        }

        summaryGrossText.text = "${moneyFormat.format(currentShift.grossProfit)} ₽"
        summaryRentText.text = if (currentShift.rent != null) "${moneyFormat.format(currentShift.rent!!)} ₽" else "не сохранена"
        summaryNetText.text = "${moneyFormat.format(currentShift.netAfterRent)} ₽"
        summarySalaryText.text = "${moneyFormat.format(currentShift.sellerSalary)} ₽"
        summaryRemainderText.text = "${moneyFormat.format(currentShift.ownerRemainder)} ₽"

        renderCurrentSales()
        renderHistory()
        updateAutoComplete()
    }

    private fun renderCurrentSales() {
        salesListContainer.removeAllViews()
        if (currentShift.sales.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Продаж за эту смену пока нет"
                textSize = 14f
                setTextColor(Color.parseColor("#8B949E"))
            }
            salesListContainer.addView(empty)
            return
        }

        currentShift.sales.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = createRoundedBg("#0D1117", 10f, "#30363D")
                setOnClickListener {
                    if (!currentShift.isClosed) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Удалить продажу?")
                            .setMessage("${item.name} (${moneyFormat.format(item.sellPrice)} ₽)")
                            .setPositiveButton("Удалить") { _, _ ->
                                currentShift.sales.removeAt(index)
                                saveData()
                                refreshAll()
                            }
                            .setNegativeButton("Отмена", null)
                            .show()
                    }
                }
            }

            val leftCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            val timeTag = if (item.time.isNotEmpty()) " • ${item.time}" else ""
            val title = TextView(this).apply {
                text = "${currentShift.sales.size - index}. ${item.name}$timeTag"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F0F6FC"))
            }
            val sub = TextView(this).apply {
                text = "Закуп: ${moneyFormat.format(item.buyPrice)} ₽  →  Продажа: ${moneyFormat.format(item.sellPrice)} ₽"
                textSize = 12f
                setTextColor(Color.parseColor("#8B949E"))
                setPadding(0, dp(2), 0, 0)
            }
            leftCol.addView(title)
            leftCol.addView(sub)

            val profitBadge = TextView(this).apply {
                val sign = if (item.profit >= 0) "+" else ""
                text = "$sign${moneyFormat.format(item.profit)} ₽"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (item.profit >= 0) Color.parseColor("#3FB950") else Color.parseColor("#F85149"))
            }

            row.addView(leftCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(profitBadge)
            salesListContainer.addView(row, marginBottom(8))
        }
    }

    private fun renderHistory() {
        historyContainer.removeAllViews()
        shifts.forEach { shift ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = createRoundedBg("#0D1117", 10f, "#30363D")
                setOnClickListener { showShiftSalesDialog(shift) }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val startTag = if (shift.startTime.isNotEmpty()) " (${shift.startTime})" else ""
            val currentTag = if (shift.id == currentShift.id) " • текущая" else ""
            val dateLbl = TextView(this).apply {
                text = "${shift.date}$startTag$currentTag"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F0F6FC"))
            }
            val netLbl = TextView(this).apply {
                text = "Остаток: ${moneyFormat.format(shift.ownerRemainder)} ₽"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#3FB950"))
            }
            topRow.addView(dateLbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            topRow.addView(netLbl)
            card.addView(topRow)

            val details = TextView(this).apply {
                val rentStr = if (shift.rent != null) "${moneyFormat.format(shift.rent!!)} ₽" else "не сохранена"
                text = "Продаж: ${shift.sales.size} (нажмите, чтобы открыть список) | Аренда: $rentStr\n" +
                        "Грязная: ${moneyFormat.format(shift.grossProfit)} ₽ | Чистая: ${moneyFormat.format(shift.netAfterRent)} ₽\n" +
                        "Зарплата (60%): ${moneyFormat.format(shift.sellerSalary)} ₽"
                textSize = 12f
                setTextColor(Color.parseColor("#8B949E"))
                setPadding(0, dp(6), 0, dp(8))
            }
            card.addView(details)

            val btnsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val btnImg = createButton("📸 Чек в Telegram", "#1F6FEB", Color.WHITE).apply {
                textSize = 12f
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener { shareShiftAsImage(shift) }
            }
            val btnCsv = createButton("📄 Excel за смену", "#21262D", Color.parseColor("#C9D1D9")).apply {
                textSize = 12f
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = createRoundedBg("#21262D", 10f, "#30363D")
                setOnClickListener { exportExcelAndShare(listOf(shift), "smena_${shift.date.replace('.', '_').replace(' ', '_')}.csv") }
            }
            btnsRow.addView(btnImg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            })
            btnsRow.addView(btnCsv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(btnsRow)

            historyContainer.addView(card, marginBottom(10))
        }
    }

    private fun showShiftSalesDialog(shift: ShiftRecord) {
        val sb = StringBuilder()
        if (shift.startTime.isNotEmpty()) {
            sb.append("Начало смены: ${shift.startTime}\n")
        }
        sb.append("Статус: ${if (shift.isClosed) "Закрыта" else "Открыта"}\n\n")

        if (shift.sales.isEmpty()) {
            sb.append("Продаж за эту смену не было.")
        } else {
            shift.sales.asReversed().forEachIndexed { idx, item ->
                val tStr = if (item.time.isNotEmpty()) "[${item.time}] " else ""
                val sign = if (item.profit >= 0) "+" else ""
                sb.append("${idx + 1}. $tStr${item.name}\n")
                sb.append("   Закуп: ${moneyFormat.format(item.buyPrice)} ₽ → Продажа: ${moneyFormat.format(item.sellPrice)} ₽ ($sign${moneyFormat.format(item.profit)} ₽)\n\n")
            }
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("Продажи: ${shift.date}")
            .setMessage(sb.toString().trim())
            .setPositiveButton("Закрыть", null)

        if (shift.id != currentShift.id) {
            builder.setNeutralButton("Переключиться на смену") { _, _ ->
                currentShift = shift
                rentInput.setText(if (shift.rent != null) formatCleanNumber(shift.rent!!) else "")
                refreshAll()
            }
        }
        builder.show()
    }

    private fun updateAutoComplete() {
        val uniqueItems = mutableMapOf<String, SaleItem>()
        shifts.forEach { s ->
            s.sales.forEach { item ->
                if (!uniqueItems.containsKey(item.name.lowercase())) {
                    uniqueItems[item.name.lowercase()] = item
                }
            }
        }
        val names = uniqueItems.values.map { it.name }
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, names)
        nameInput.setAdapter(adapter)
        nameInput.setOnItemClickListener { _, _, position, _ ->
            val selectedName = adapter.getItem(position) ?: return@setOnItemClickListener
            val found = uniqueItems[selectedName.lowercase()]
            if (found != null) {
                buyInput.setText(formatCleanNumber(found.buyPrice))
                sellInput.setText(formatCleanNumber(found.sellPrice))
            }
        }
    }
    private fun shareShiftAsImage(shift: ShiftRecord) {
        try {
            val width = 1080
            val padding = 54f
            val rowHeight = 86f
            val salesCount = maxOf(1, shift.sales.size)
            val height = (580 + salesCount * rowHeight + 420).toInt()

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val paintTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#111827")
                textSize = 52f
                typeface = Typeface.DEFAULT_BOLD
            }
            val paintSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#4B5563")
                textSize = 34f
            }
            val paintHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1D4ED8")
                textSize = 36f
                typeface = Typeface.DEFAULT_BOLD
            }
            val paintItem = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#111827")
                textSize = 32f
                typeface = Typeface.DEFAULT_BOLD
            }
            val paintItemSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6B7280")
                textSize = 26f
            }
            val paintProfit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#059669")
                textSize = 32f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.RIGHT
            }
            val paintLine = Paint().apply {
                color = Color.parseColor("#D1D5DB")
                strokeWidth = 3f
            }

            var y = 85f
            canvas.drawText("ОТЧЁТ ПО СМЕНЕ", padding, y, paintTitle)
            y += 52f
            val statusStr = if (shift.isClosed) "Закрыта" else "Открыта"
            val startStr = if (shift.startTime.isNotEmpty()) " • Старт: ${shift.startTime}" else ""
            canvas.drawText("Дата: ${shift.date}$startStr • $statusStr", padding, y, paintSub)
            y += 35f
            canvas.drawLine(padding, y, width - padding, y, paintLine)
            y += 55f

            canvas.drawText("ПРОДАЖИ (${shift.sales.size})", padding, y, paintHeader)
            y += 45f

            if (shift.sales.isEmpty()) {
                canvas.drawText("Продаж за смену не было", padding, y, paintSub)
                y += rowHeight
            } else {
                val ordered = shift.sales.asReversed()
                ordered.forEachIndexed { idx, item ->
                    val timePrefix = if (item.time.isNotEmpty()) "[${item.time}] " else ""
                    val fullTitle = "${idx + 1}. $timePrefix${item.name}"
                    val shortName = if (fullTitle.length > 38) fullTitle.take(37) + "…" else fullTitle
                    canvas.drawText(shortName, padding, y, paintItem)
                    val sign = if (item.profit >= 0) "+" else ""
                    paintProfit.color = if (item.profit >= 0) Color.parseColor("#059669") else Color.parseColor("#DC2626")
                    canvas.drawText("$sign${moneyFormat.format(item.profit)} ₽", width - padding, y, paintProfit)
                    y += 34f
                    canvas.drawText(
                        "Закуп: ${moneyFormat.format(item.buyPrice)} ₽  |  Продажа: ${moneyFormat.format(item.sellPrice)} ₽",
                        padding + 28f,
                        y,
                        paintItemSub
                    )
                    y += 52f
                }
            }

            y += 15f
            canvas.drawLine(padding, y, width - padding, y, paintLine)
            y += 55f
            canvas.drawText("ИТОГИ СМЕНЫ", padding, y, paintHeader)
            y += 50f

            val paintVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#111827")
                textSize = 34f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.RIGHT
            }

            fun drawTotalLine(label: String, value: String, highlightColor: Int? = null, boldLarge: Boolean = false) {
                paintSub.color = highlightColor ?: Color.parseColor("#374151")
                paintSub.typeface = if (boldLarge) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                paintSub.textSize = if (boldLarge) 38f else 34f

                paintVal.color = highlightColor ?: Color.parseColor("#111827")
                paintVal.textSize = if (boldLarge) 40f else 34f

                canvas.drawText(label, padding, y, paintSub)
                canvas.drawText(value, width - padding, y, paintVal)
                y += if (boldLarge) 58f else 48f
            }

            val rentText = if (shift.rent != null) "${moneyFormat.format(shift.rent!!)} ₽" else "не указана"
            drawTotalLine("Прибыль продаж:", "${moneyFormat.format(shift.grossProfit)} ₽")
            drawTotalLine("Аренда за смену:", rentText)
            drawTotalLine("Итог после аренды:", "${moneyFormat.format(shift.netAfterRent)} ₽")
            y += 10f
            drawTotalLine("Зарплата продавца (60%):", "${moneyFormat.format(shift.sellerSalary)} ₽", Color.parseColor("#1D4ED8"), true)
            drawTotalLine("Остаток после з/п:", "${moneyFormat.format(shift.ownerRemainder)} ₽", Color.parseColor("#059669"), true)

            val reportsDir = File(cacheDir, "reports").apply { mkdirs() }
            val imgFile = File(reportsDir, "otchet_${shift.date.replace('.', '_').replace(' ', '_')}.png")
            FileOutputStream(imgFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()

            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", imgFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Отправить чек смены в Telegram"))
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка создания скриншота: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun exportExcelAndShare(targetShifts: List<ShiftRecord>, fileName: String) {
        try {
            val sb = StringBuilder()
            sb.append("Дата смены;Начало смены;Статус;Время продажи;Наименование;Закуп;Цена продажи;Прибыль позиции;Аренда смены;Зарплата продавца 60%;Остаток после з/п\n")

            targetShifts.forEach { shift ->
                val status = if (shift.isClosed) "Закрыта" else "Открыта"
                val rentStr = shift.rent?.let { formatCleanNumber(it) } ?: "0"
                val salStr = formatCleanNumber(shift.sellerSalary)
                val remStr = formatCleanNumber(shift.ownerRemainder)

                if (shift.sales.isEmpty()) {
                    sb.append("${shift.date};${shift.startTime};$status;;Нет продаж;0;0;0;$rentStr;$salStr;$remStr\n")
                } else {
                    shift.sales.asReversed().forEachIndexed { idx, item ->
                        val sCol = if (idx == 0) rentStr else ""
                        val salCol = if (idx == 0) salStr else ""
                        val remCol = if (idx == 0) remStr else ""
                        sb.append(
                            "${shift.date};${shift.startTime};$status;${item.time};${item.name.replace(';', ',')};" +
                            "${formatCleanNumber(item.buyPrice)};${formatCleanNumber(item.sellPrice)};" +
                            "${formatCleanNumber(item.profit)};$sCol;$salCol;$remCol\n"
                        )
                    }
                }
            }

            val reportsDir = File(cacheDir, "reports").apply { mkdirs() }
            val csvFile = File(reportsDir, fileName)
            FileOutputStream(csvFile).use { out ->
                out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                out.write(sb.toString().toByteArray(Charsets.UTF_8))
            }

            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", csvFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Открыть или отправить в Telegram / Excel"))
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка экспорта: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadData() {
        shifts.clear()
        val raw = prefs.getString("shifts_json", null)
        if (raw != null) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id", UUID.randomUUID().toString())
                    val date = obj.getString("date")
                    val startTime = obj.optString("startTime", "")
                    val rent = if (obj.isNull("rent")) null else obj.getDouble("rent")
                    val isClosed = obj.optBoolean("isClosed", false)
                    val salesArr = obj.getJSONArray("sales")
                    val salesList = mutableListOf<SaleItem>()
                    for (j in 0 until salesArr.length()) {
                        val sObj = salesArr.getJSONObject(j)
                        salesList.add(
                            SaleItem(
                                id = sObj.optString("id", UUID.randomUUID().toString()),
                                time = sObj.optString("time", ""),
                                name = sObj.getString("name"),
                                buyPrice = sObj.getDouble("buyPrice"),
                                sellPrice = sObj.getDouble("sellPrice")
                            )
                        )
                    }
                    shifts.add(ShiftRecord(id = id, date = date, startTime = startTime, rent = rent, isClosed = isClosed, sales = salesList))
                }
            } catch (_: Exception) {}
        }

        val today = getTodayDate()
        var changed = false
        shifts.forEach { shift ->
            if (!shift.date.startsWith(today) && !shift.isClosed) {
                shift.isClosed = true
                changed = true
            }
        }

        val existingToday = shifts.find { it.date.startsWith(today) }
        if (existingToday != null) {
            currentShift = existingToday
            if (changed) saveData()
        } else {
            val defaultRent = if (prefs.contains("last_rent")) prefs.getFloat("last_rent", 0f).toDouble() else null
            currentShift = ShiftRecord(date = today, startTime = getCurrentTime(), rent = defaultRent)
            shifts.add(0, currentShift)
            saveData()
        }
    }

    private fun saveData() {
        val arr = JSONArray()
        shifts.forEach { shift ->
            val obj = JSONObject().apply {
                put("id", shift.id)
                put("date", shift.date)
                put("startTime", shift.startTime)
                if (shift.rent == null) put("rent", JSONObject.NULL) else put("rent", shift.rent)
                put("isClosed", shift.isClosed)
                val sArr = JSONArray()
                shift.sales.forEach { item ->
                    sArr.put(JSONObject().apply {
                        put("id", item.id)
                        put("time", item.time)
                        put("name", item.name)
                        put("buyPrice", item.buyPrice)
                        put("sellPrice", item.sellPrice)
                    })
                }
                put("sales", sArr)
            }
            arr.put(obj)
        }
        prefs.edit().putString("shifts_json", arr.toString()).apply()
    }

    private fun getTodayDate(): String {
        return SimpleDateFormat("dd.MM.yyyy", Locale("ru", "RU")).format(Date())
    }

    private fun getCurrentTime(): String {
        return SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(Date())
    }

    private fun formatCleanNumber(v: Double): String {
        return if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v)
    }

    private fun addSummaryRow(parent: LinearLayout, label: String, isBig: Boolean, valueColorHex: String = "#F0F6FC"): TextView {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        val lbl = TextView(this).apply {
            text = label
            textSize = if (isBig) 16f else 14f
            typeface = if (isBig) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextColor(Color.parseColor("#8B949E"))
        }
        val valView = TextView(this).apply {
            textSize = if (isBig) 18f else 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(valueColorHex))
        }
        row.addView(lbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(valView)
        parent.addView(row)
        return valView
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = createRoundedBg("#161B22", 14f, "#30363D")
        }
    }

    private fun createCardTitle(title: String): TextView {
        return TextView(this).apply {
            text = title
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F0F6FC"))
            setPadding(0, 0, 0, dp(12))
        }
    }

    private fun createInputField(hintText: String, type: Int): EditText {
        return EditText(this).apply {
            hint = hintText
            inputType = type
            textSize = 15f
            setTextColor(Color.parseColor("#F0F6FC"))
            setHintTextColor(Color.parseColor("#6E7681"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = createRoundedBg("#0D1117", 10f, "#30363D")
        }
    }

    private fun createButton(label: String, bgHex: String, textColor: Int): TextView {
        return TextView(this).apply {
            text = label
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = createRoundedBg(bgHex, 10f, null)
        }
    }

    private fun createRoundedBg(fillHex: String, radiusDp: Float, strokeHex: String?): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) {
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun marginBottom(dpVal: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(dpVal)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
