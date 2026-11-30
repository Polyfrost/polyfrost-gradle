package org.polyfrost.gradle.features.validation

import java.io.FilterReader
import java.io.Reader
import java.io.StringReader

class ModJsonFilter(input: Reader) : FilterReader(input) {
    var plan: String = ""

    private var output: Reader? = null

    private fun output(): Reader = output ?: StringReader(transform(`in`.readText())).also { output = it }

    private fun transform(text: String): String =
        if (plan.isEmpty()) text else ModJsonTransform.apply(text, ModJsonTransform.decode(plan))

    override fun read(): Int = output().read()

    override fun read(cbuf: CharArray, off: Int, len: Int): Int = output().read(cbuf, off, len)

    override fun skip(n: Long): Long = output().skip(n)

    override fun ready(): Boolean = output().ready()

    override fun markSupported(): Boolean = false

    override fun close() {
        output?.close()
        super.close()
    }
}
