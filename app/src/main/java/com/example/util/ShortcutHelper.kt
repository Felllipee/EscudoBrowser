package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.adblock.UrlHelper

object ShortcutHelper {

    fun pinWebsiteToHomeScreen(context: Context, title: String, url: String) {
        if (url.isBlank()) return
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Toast.makeText(
                context,
                "Seu launcher não permite fixar atalhos na tela inicial.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val label = title.trim().ifBlank { UrlHelper.displayHostOrUrl(url) }.take(24)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val shortcutInfo = ShortcutInfoCompat.Builder(context, "escudo_${url.hashCode()}")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()

        val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcutInfo, null)
        if (requested) {
            Toast.makeText(
                context,
                "Atalho \"$label\" enviado para a tela inicial!",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
