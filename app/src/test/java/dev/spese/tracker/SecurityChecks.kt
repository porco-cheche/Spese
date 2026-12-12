package dev.spese.tracker

fun securityChecks(): ByteArray {
    val password="a genuinely strong test password".toCharArray()
    val plain="private test payload".toByteArray()
    val encrypted=BackupCrypto.encrypt(plain,password)
    check(BackupCrypto.decrypt(encrypted,password).contentEquals(plain))
    check(!encrypted.contentEquals(BackupCrypto.encrypt(plain,password)))
    check(runCatching { BackupCrypto.decrypt(encrypted,"incorrect test password".toCharArray()) }.isFailure)
    for(i in listOf(0,8,12,28,40,encrypted.lastIndex)) {
        val modified=encrypted.clone();modified[i]=(modified[i].toInt() xor 1).toByte()
        check(runCatching { BackupCrypto.decrypt(modified,password) }.isFailure)
    }
    check(runCatching { BackupCrypto.decrypt(encrypted.copyOf(encrypted.size-1),password) }.isFailure)
    check(runCatching { BackupCrypto.encrypt(plain,"short".toCharArray()) }.isFailure)
    check(hardenedCsv("＝1+1").startsWith("\"'"))
    check(hardenedCsv("\u200B=1+1").startsWith("\"'"))
    check(hardenedCsv("\t=1+1").startsWith("\"'"))
    check(hardenedCsv("normal")=="\"normal\"")
    check(LedgerCurrency.format(125,"EUR",java.util.Locale.US).contains("€"))
    check(LedgerCurrency.format(125,"GBP",java.util.Locale.US).contains("£"))
    check(!LedgerCurrency.valid("JPY"))
    check(SmsParser.parse("Card purchase. Amount: EUR 12.50, Merchant: TEST STORE. Info: hidden") == SmsParser.Parsed(1250,"TEST STORE"))
    check(SmsParser.parse("Card payment. Amount: 5.19 EUR, at: TEST SHOP. Reference: hidden") == SmsParser.Parsed(519,"TEST SHOP"))
    check(SmsParser.parse("Card purchase declined. Amount: EUR 12.50, Merchant: TEST STORE") == null)
    check(SmsParser.parse("Card purchase. Amount: EUR 1,234.56, Merchant: TEST STORE") == SmsParser.Parsed(123456,"TEST STORE"))
    check(SmsParser.parse("Card purchase. Amount: USD 12.50, Merchant: TEST STORE") == null)
    check(SmsParser.parse("Card purchase. Amount: EUR 12.345, Merchant: TEST STORE") == null)
    val x=ExcelFile.create(listOf(ExcelFile.Sheet("Transactions", listOf(listOf(ExcelFile.text("Merchant"),ExcelFile.text("Amount")),listOf(ExcelFile.text("=1+1"),ExcelFile.number(1234)),listOf(ExcelFile.text("< & \" test 😀"),ExcelFile.number(-100))))))
    java.util.zip.ZipInputStream(x.inputStream()).use { z ->
        var sheet="";while(true){val e=z.nextEntry?:break;if(e.name=="xl/worksheets/sheet1.xml")sheet=z.readBytes().toString(Charsets.UTF_8)}
        check("t=\"inlineStr\"" in sheet && "<f>" !in sheet && "<v>12.34</v>" in sheet)
    }
    password.fill('\u0000')
    println("OK: 24 security, currency, English SMS and XLSX checks")
    return x
}
