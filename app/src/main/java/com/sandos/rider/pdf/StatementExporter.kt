package com.sandos.rider.pdf

import com.sandos.rider.data.api.MonthlyStatement
import com.sandos.rider.i18n.Lang

/** Renders a [MonthlyStatement] to a shareable PDF and returns its content:// URI as a string. */
fun interface StatementExporter {
    suspend fun export(statement: MonthlyStatement, lang: Lang): Result<String>
}
