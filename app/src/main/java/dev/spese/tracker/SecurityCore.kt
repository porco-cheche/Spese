package dev.spese.tracker

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

/** Versioned portable backup envelope. Header is authenticated, not secret. */
object BackupCrypto {
    private val magic = "STBACK01".toByteArray(Charsets.US_ASCII)
    const val maxPlain = 16 * 1024 * 1024
    const val rounds = 600_000
    private val rng = SecureRandom()
    fun random(n: Int) = ByteArray(n).also(rng::nextBytes)
    fun derive(password: CharArray, salt: ByteArray, iterations: Int = rounds): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        require(password.size in 12..256 && plain.size <= maxPlain)
        val salt = random(16); val nonce = random(12)
        val header = magic + ByteBuffer.allocate(4).putInt(rounds).array() + salt + nonce
        val key = derive(password, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            header + cipher.doFinal(plain)
        } finally { key.fill(0) }
    }
    fun decrypt(file: ByteArray, password: CharArray): ByteArray {
        require(file.size in 56..(maxPlain + 56) && password.size in 12..256)
        require(file.copyOfRange(0,8).contentEquals(magic))
        require(ByteBuffer.wrap(file,8,4).int == rounds)
        val header = file.copyOfRange(0,40)
        val key = derive(password, file.copyOfRange(12,28))
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key,"AES"), GCMParameterSpec(128,file.copyOfRange(28,40)))
            cipher.updateAAD(header)
            cipher.doFinal(file,40,file.size-40)
        } finally { key.fill(0) }
    }
}

/** Inline strings are never formulas. No external links, macros or shared-string dependencies. */
object ExcelFile {
    sealed class Cell { data class Text(val value: String): Cell(); data class Number(val value: String): Cell() }
    data class Sheet(val name: String, val rows: List<List<Cell>>)
    fun text(s: String) = Cell.Text(s)
    fun number(n: Long) = Cell.Number(java.math.BigDecimal.valueOf(n,2).toPlainString())
    private fun esc(s: String): String = buildString {
        val clean = s.replace(Regex("_x[0-9a-fA-F]{4}_")) { "_x005F_" + it.value.drop(1) }
        clean.codePoints().forEach { cp ->
            when(cp) { 38 -> append("&amp;"); 60 -> append("&lt;"); 62 -> append("&gt;"); 34 -> append("&quot;"); 39 -> append("&apos;")
                else -> if(cp == 9 || cp == 10 || cp == 13 || cp in 32..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF) appendCodePoint(cp) }
        }
    }
    private fun column(i: Int): String { var n=i+1; var s=""; while(n>0){n--;s=('A'+(n%26))+s;n/=26};return s }
    fun create(sheets: List<Sheet>): ByteArray {
        require(sheets.isNotEmpty() && sheets.size <= 10 && sheets.map{it.name}.distinct().size==sheets.size)
        require(sheets.all { it.name.matches(Regex("[A-Za-z0-9 ]{1,31}")) && it.rows.size <= 100_001 && it.rows.all { row -> row.size in 1..32 } })
        val bytes=ByteArrayOutputStream()
        val ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg="http://schemas.openxmlformats.org/package/2006/relationships"
        ZipOutputStream(bytes).use { zip ->
            fun entry(name:String, data:String){zip.putNextEntry(ZipEntry(name));zip.write(data.toByteArray(Charsets.UTF_8));zip.closeEntry()}
            entry("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"+sheets.indices.joinToString(""){"<Override PartName=\"/xl/worksheets/sheet${it+1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"}+"</Types>")
            entry("_rels/.rels","<Relationships xmlns=\"$pkg\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            entry("xl/workbook.xml","<workbook xmlns=\"$ns\" xmlns:r=\"$rel\"><sheets>"+sheets.mapIndexed{i,s->"<sheet name=\"${esc(s.name)}\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"/>"}.joinToString("")+"</sheets></workbook>")
            entry("xl/_rels/workbook.xml.rels","<Relationships xmlns=\"$pkg\">"+sheets.indices.joinToString(""){"<Relationship Id=\"rId${it+1}\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet${it+1}.xml\"/>"}+"</Relationships>")
            sheets.forEachIndexed { index, sheet ->
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet${index+1}.xml"))
                fun write(s:String)=zip.write(s.toByteArray(Charsets.UTF_8))
                write("<worksheet xmlns=\"$ns\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><sheetData>")
                sheet.rows.forEachIndexed { i,row ->
                    write("<row r=\"${i+1}\">")
                    row.forEachIndexed { j,cell ->
                        val ref=column(j)+(i+1)
                        when(cell){is Cell.Text -> write("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(cell.value.take(32767))}</t></is></c>")
                            is Cell.Number -> {require(cell.value.matches(Regex("-?\\d+(?:\\.\\d+)?")));write("<c r=\"$ref\" t=\"n\"><v>${cell.value}</v></c>")}}
                    }
                    write("</row>")
                }
                write("</sheetData>")
                if(sheet.rows.isNotEmpty())write("<autoFilter ref=\"A1:${column(sheet.rows.first().size-1)}${sheet.rows.size}\"/>")
                write("</worksheet>");zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}

fun hardenedCsv(value: String): String {
    val normalized = Normalizer.normalize(value, Normalizer.Form.NFKC)
    val first = normalized.dropWhile { it.isWhitespace() || Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() }.firstOrNull()
    val safe = if(first in listOf('=','+','-','@') || value.firstOrNull() in listOf('\t','\n','\r')) "'$value" else value
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

/** Pure decision logic for biometric unlock, kept JVM-testable. */
enum class BiometricGate { DISABLED, READY, NEEDS_REACTIVATION, UNAVAILABLE }

fun biometricGateDecision(lockEnabled: Boolean, desired: Boolean, bound: Boolean, keyPresent: Boolean, available: Boolean): BiometricGate = when {
    !lockEnabled || !desired -> BiometricGate.DISABLED
    !bound || !keyPresent -> BiometricGate.NEEDS_REACTIVATION
    !available -> BiometricGate.UNAVAILABLE
    else -> BiometricGate.READY
}
