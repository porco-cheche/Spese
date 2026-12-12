package dev.spese.tracker

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

object UiLabels {
    fun category(ctx:Context,id:String?):String = when(id){
        "Spesa"->ctx.getString(R.string.cat_groceries);"Ristoranti"->ctx.getString(R.string.cat_dining)
        "Trasporti"->ctx.getString(R.string.cat_transport);"Casa"->ctx.getString(R.string.cat_home)
        "Salute"->ctx.getString(R.string.cat_health);"Svago"->ctx.getString(R.string.cat_leisure)
        "Shopping"->ctx.getString(R.string.cat_shopping);"Altro"->ctx.getString(R.string.cat_other)
        "All"->ctx.getString(R.string.cat_all);else->id.orEmpty()
    }
    fun merchant(ctx:Context,id:String):String=when(id){"SCONOSCIUTO"->ctx.getString(R.string.unknown_merchant);"CONTANTI"->ctx.getString(R.string.cash_merchant);"CARTA"->ctx.getString(R.string.card_merchant);else->id}
}
@Composable fun localizedCategory(id:String?)=UiLabels.category(LocalContext.current,id)
@Composable fun localizedMerchant(id:String)=UiLabels.merchant(LocalContext.current,id)

@Composable fun paymentLabel(cash:Boolean) = androidx.compose.ui.res.stringResource(if(cash) R.string.ui_cash_758ec5 else R.string.ui_card_4d4ce7)
@Composable fun filterLabel(id:String) = when(id) { "Cash" -> paymentLabel(true); "Card" -> paymentLabel(false); "All" -> localizedCategory("All"); else -> id }
@Composable fun themeLabel(id:String) = when(id) { "System" -> androidx.compose.ui.res.stringResource(R.string.theme_system); "Light" -> androidx.compose.ui.res.stringResource(R.string.theme_light); "Dark" -> androidx.compose.ui.res.stringResource(R.string.theme_dark); else -> id }
