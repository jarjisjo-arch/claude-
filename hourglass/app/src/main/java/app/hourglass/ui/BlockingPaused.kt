package app.hourglass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hourglass.R
import app.hourglass.data.ActiveSession
import app.hourglass.data.Goal
import app.hourglass.focus.AppCatalog
import app.hourglass.focus.BlockingGaps
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.ui.theme.Hg

/**
 * False once the gap is fixed: it came while Hourglass wasn't allowed to keep running in the
 * background, and now it is.
 */
fun BlockingGaps.Gap.stillApplies(perms: PermissionState): Boolean = !perms.background || backgroundAllowed

/** What to say about [gap]: what happened, then what stops it; null once it's fixed. */
@Composable
private fun pausedText(gap: BlockingGaps.Gap, perms: PermissionState): String? {
    if (!gap.stillApplies(perms)) return null
    val context = LocalContext.current
    val what = gap.pkg?.let { pkg ->
        val name = remember(pkg) { AppCatalog.label(context, pkg) }
        stringResource(R.string.paused_app_opened, name)
    } ?: stringResource(R.string.paused_blocking_off)
    return what + " " + stringResource(if (perms.background) R.string.paused_fix_samsung else R.string.paused_fix_allow)
}

/**
 * On the Week tab, after the phone paused Hourglass and a blocked app opened: what happened, and
 * the one switch that stops it (or, when that's already on, what else to turn off).
 */
@Composable
fun BlockingPausedCard(gap: BlockingGaps.Gap, perms: PermissionState) {
    val text = pausedText(gap, perms) ?: return
    val context = LocalContext.current
    val c = Hg.colors
    HgCard(
        color = c.danger.copy(alpha = if (c.isDark) 0.12f else 0.10f),
        border = c.danger.copy(alpha = 0.25f),
        shape = RoundedCornerShape(22.dp),
        padding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(HgIcons.Warning, null, tint = c.danger, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.paused_title), style = Hg.type.titleSmall, color = c.text)
        }
        Gap(8.dp)
        Text(text, style = Hg.type.bodyMedium, color = c.text)
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (perms.background) {
                HgButton(stringResource(R.string.ok), BlockingGaps::dismiss, style = ButtonStyle.Ghost, size = ButtonSize.S)
            } else {
                HgButton(stringResource(R.string.not_now), BlockingGaps::dismiss, style = ButtonStyle.Ghost, size = ButtonSize.S)
                HgButton(stringResource(R.string.allow_background), { Permissions.allowBackground(context) }, size = ButtonSize.S)
            }
        }
    }
}

/**
 * On the session screen: after a gap, the same as [BlockingPausedCard], as a dialog. Otherwise,
 * once per session that blocks apps, asks for Hourglass to keep running in the background if it
 * may not yet: without that, Samsung phones pause it soon after the screen goes off, and blocked
 * apps open until Hourglass is opened again.
 */
@Composable
fun BlockingDialogs(active: ActiveSession, goal: Goal, perms: PermissionState) {
    val context = LocalContext.current
    val gap by BlockingGaps.last.collectAsStateWithLifecycle()
    val gapText = gap?.let { pausedText(it, perms) }
    val wouldAsk = active.isRunning && active.focus(goal).blocksApps && perms.appBlocking && !perms.background
    var asking by remember(active.id) { mutableStateOf(false) }
    LaunchedEffect(active.id, wouldAsk) {
        // Once per session; when a gap is shown, its dialog is the one that asks.
        if (wouldAsk && BlockingGaps.firstAskFor(active.id)) asking = gapText == null
    }

    if (gapText != null) {
        val done = {
            asking = false
            BlockingGaps.dismiss()
        }
        HgDialog(
            onDismiss = done,
            icon = HgIcons.Warning,
            title = stringResource(R.string.paused_title),
            confirmLabel = stringResource(if (perms.background) R.string.ok else R.string.allow_background),
            onConfirm = {
                // Asking keeps it up: it goes once Hourglass may keep running (or with Not now).
                if (perms.background) done() else Permissions.allowBackground(context)
            },
            dismissLabel = if (perms.background) null else stringResource(R.string.not_now),
            text = { Text(gapText, style = Hg.type.bodyMedium) },
        )
    } else if (asking && wouldAsk) {
        HgDialog(
            onDismiss = { asking = false },
            icon = HgIcons.Ban,
            title = stringResource(R.string.keep_on_title),
            confirmLabel = stringResource(R.string.allow_background),
            onConfirm = {
                asking = false
                Permissions.allowBackground(context)
            },
            dismissLabel = stringResource(R.string.not_now),
            text = { Text(stringResource(R.string.keep_on_text), style = Hg.type.bodyMedium) },
        )
    }
}
