package com.example.util

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.model.Book
import com.example.model.ImportedBookDraft
import org.json.JSONArray
import org.json.JSONObject

/**
 * Retains WebView reference while Android PrintManager creates the PDF/print document adapter.
 */
class ReportPrinter {
    private var activeWebView: WebView? = null

    fun buildReportHtml(
        studentName: String,
        periodText: String,
        reportDateText: String,
        books: List<Book>
    ): String {
        val totalPages = books.sumOf { it.pages }
        val rowsBuilder = StringBuilder()

        books.forEachIndexed { index, book ->
            val safeTitle = TextUtils.htmlEncode(book.title)
            val safeNote = book.notes?.takeIf { it.isNotBlank() }?.let {
                "<div class=\"note\">${TextUtils.htmlEncode(it)}</div>"
            } ?: ""
            rowsBuilder.append(
                """
                <tr>
                    <td class="col-no">${index + 1}</td>
                    <td class="col-title"><span class="book-name">$safeTitle</span>$safeNote</td>
                    <td class="col-date">${DateUtils.formatDateTr(book.readDate)}</td>
                    <td class="col-pages">${book.pages}</td>
                    <td class="col-sign"></td>
                </tr>
                """.trimIndent()
            )
        }

        val studentBlock = if (studentName.isNotBlank()) {
            "<span><strong>Öğrenci:</strong> ${TextUtils.htmlEncode(studentName)}</span>"
        } else {
            ""
        }

        return """
            <!DOCTYPE html>
            <html lang="tr">
            <head>
              <meta charset="UTF-8" />
              <style>
                @page { size: A4 portrait; margin: 14mm; }
                body {
                  font-family: -apple-system, Roboto, "Segoe UI", sans-serif;
                  color: #182327;
                  margin: 0;
                  padding: 4px 2px;
                }
                .header {
                  border-bottom: 2px solid #183640;
                  padding-bottom: 6px;
                  margin-bottom: 10px;
                }
                h1 {
                  text-align: center;
                  font-size: 18px;
                  letter-spacing: 0.6px;
                  color: #183640;
                  margin: 0 0 6px 0;
                }
                .meta {
                  display: flex;
                  justify-content: space-between;
                  flex-wrap: wrap;
                  gap: 6px;
                  font-size: 11.5px;
                  color: #334348;
                }
                table {
                  width: 100%;
                  border-collapse: collapse;
                  font-size: 11.5px;
                  line-height: 1.25;
                }
                thead { display: table-header-group; }
                tr { page-break-inside: avoid; }
                th, td {
                  border: 1px solid #35474D;
                  padding: 3px 6px;
                  vertical-align: middle;
                }
                th {
                  background-color: #EFE8DB;
                  color: #183640;
                  font-weight: 700;
                  font-size: 11.5px;
                  padding: 4px 6px;
                }
                tbody tr:nth-child(even) { background-color: #FAF7F2; }
                .col-no { width: 34px; text-align: center; font-weight: 600; }
                .col-title { text-align: left; }
                .book-name { font-weight: 600; }
                .note { font-size: 9.5px; line-height: 1.15; color: #526066; margin-top: 1px; }
                .col-date { width: 88px; text-align: center; white-space: nowrap; }
                .col-pages { width: 68px; text-align: right; white-space: nowrap; font-weight: 600; }
                .col-sign { width: 138px; text-align: center; }
                tfoot td {
                  background-color: #DCECE4;
                  color: #183640;
                  font-weight: 700;
                  font-size: 12px;
                  padding: 5px 6px;
                }
                .footer-note {
                  margin-top: 10px;
                  font-size: 10px;
                  color: #617075;
                  text-align: right;
                }
              </style>
            </head>
            <body>
              <div class="header">
                <h1>KİTAP OKUMA RAPORU</h1>
                <div class="meta">
                  $studentBlock
                  <span><strong>Dönem:</strong> ${TextUtils.htmlEncode(periodText)}</span>
                  <span><strong>Rapor Tarihi:</strong> ${TextUtils.htmlEncode(reportDateText)}</span>
                </div>
              </div>
              <table>
                <thead>
                  <tr>
                    <th class="col-no">Sıra</th>
                    <th class="col-title">Kitabın Adı</th>
                    <th class="col-date">Okunduğu Tarih</th>
                    <th class="col-pages">Sayfa</th>
                    <th class="col-sign">Veli İmzası</th>
                  </tr>
                </thead>
                <tbody>
                  $rowsBuilder
                </tbody>
                <tfoot>
                  <tr>
                    <td colspan="3">Toplam Okunan Kitap: ${books.size}</td>
                    <td style="text-align:right; white-space:nowrap;">$totalPages sayfa</td>
                    <td></td>
                  </tr>
                </tfoot>
              </table>
              <div class="footer-note">Okuma Defteri ile oluşturuldu.</div>
            </body>
            </html>
        """.trimIndent()
    }

    fun printReport(
        context: Context,
        jobName: String,
        studentName: String,
        periodText: String,
        reportDateText: String,
        books: List<Book>,
        onError: () -> Unit
    ) {
        try {
            val html = buildReportHtml(studentName, periodText, reportDateText, books)
            val webView = WebView(context)
            webView.settings.javaScriptEnabled = false
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    try {
                        val printManager =
                            context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                        if (printManager == null) {
                            onError()
                            return
                        }
                        val adapter = webView.createPrintDocumentAdapter(jobName)
                        val attrs = PrintAttributes.Builder()
                            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                            .build()
                        printManager.print(jobName, adapter, attrs)
                    } catch (_: Exception) {
                        onError()
                    }
                }
            }
            webView.loadDataWithBaseURL(null, html, "text/html; charset=utf-8", "UTF-8", null)
            activeWebView = webView
        } catch (_: Exception) {
            onError()
        }
    }

    fun cleanup() {
        activeWebView?.destroy()
        activeWebView = null
    }
}

object JsonBackupCodec {
    fun encodeBooks(books: List<Book>): String {
        val array = JSONArray()
        books.forEach { book ->
            val obj = JSONObject().apply {
                put("title", book.title)
                put("pages", book.pages)
                put("date", book.readDate)
                if (!book.notes.isNullOrBlank()) {
                    put("notes", book.notes)
                }
            }
            array.put(obj)
        }
        return array.toString(2)
    }

    fun decodeBooks(rawJson: String): List<ImportedBookDraft>? {
        return try {
            val array = JSONArray(rawJson)
            val result = mutableListOf<ImportedBookDraft>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim().take(150)
                val pages = obj.optLong("pages", -1L)
                val rawDate = obj.optString("readDate", "")
                    .ifBlank { obj.optString("date", "") }
                    .trim()
                val date = if (DateUtils.isValidIsoDate(rawDate)) rawDate else DateUtils.todayIsoDate()
                val notes = obj.optString("notes", "").trim().take(300).ifBlank { null }
                if (title.isNotEmpty() && pages in 1L..50000L) {
                    result.add(
                        ImportedBookDraft(
                            title = title,
                            pages = pages,
                            readDate = date,
                            notes = notes
                        )
                    )
                }
            }
            result
        } catch (_: Exception) {
            null
        }
    }
}
