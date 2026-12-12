package dev.spese.tracker

import java.io.File
fun main(args:Array<String>){
    parserChecks()
    val xlsx=securityChecks()
    if(args.isNotEmpty()) File(args[0]).writeBytes(xlsx)
}
