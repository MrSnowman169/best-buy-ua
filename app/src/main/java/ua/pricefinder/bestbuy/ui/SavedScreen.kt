package ua.pricefinder.bestbuy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.SavedItem
import ua.pricefinder.bestbuy.data.Settings

private const val ALL = "\u0000all"
private const val NONE = "\u0000none"

/** Bookmarked products, kept in folders the user names — or lets the app sort by product type. */
@Composable
fun SavedScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit, onAssistant: () -> Unit, onCompare: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val saved = settings.saved
    val lang = settings.lang ?: Lang.UK
    val ui by vm.savedUi.collectAsStateWithLifecycle()
    val compare by vm.compare.collectAsStateWithLifecycle()
    val compareUrls = remember(compare.items) { compare.items.mapTo(HashSet()) { it.url } }

    var tab by rememberSaveable { mutableStateOf(ALL) }
    // A folder can disappear (deleted, or emptied by sorting) while its tab is open.
    val folder = saved.folders.firstOrNull { it.id == tab }
    val scope = if (folder == null && tab != NONE) ALL else tab
    val items = when (scope) {
        ALL -> saved.items
        NONE -> saved.items.filter { it.folderId == null }
        else -> saved.items.filter { it.folderId == scope }
    }

    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<SavedItem?>(null) }

    Column(Modifier.fillMaxSize().background(scheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, s.back) }
            Text(s.saved, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { creating = true }) { Icon(Icons.Rounded.CreateNewFolder, s.folderNew, tint = scheme.onSurfaceVariant) }
        }

        if (saved.items.isEmpty() && saved.folders.isEmpty()) {
            CenterMessage(Icons.Rounded.BookmarkBorder, s.savedEmpty, s.savedEmptyHint, Modifier.weight(1f))
            return@Column
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FolderChip(s.folderAll, saved.items.size, scope == ALL) { tab = ALL }
            val loose = saved.items.count { it.folderId == null }
            if (saved.folders.isNotEmpty() && loose > 0) FolderChip(s.folderNone, loose, scope == NONE) { tab = NONE }
            saved.folders.forEach { f ->
                FolderChip(f.name, saved.items.count { it.folderId == f.id }, scope == f.id) { tab = f.id }
            }
        }

        // Actions for what is on screen: sort it by product type, or manage the open folder.
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = { vm.sortIntoFolders(scope.takeIf { it != ALL && it != NONE }, all = scope == ALL, lang = lang) },
                enabled = items.isNotEmpty() && !ui.sorting,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(40.dp),
            ) {
                if (ui.sorting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (ui.sorting) s.sorting else s.sortFolders, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            if (folder != null) {
                TextButton(onClick = { renaming = true }) { Text(s.folderRename) }
                IconButton(onClick = { vm.deleteFolder(folder.id); tab = ALL }) { Icon(Icons.Rounded.DeleteOutline, s.folderDelete, tint = scheme.error) }
            }
        }
        AnimatedVisibility(ui.result != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val r = ui.result
            Text(
                if (r == null) "" else if (r.moved == 0 && r.left == 0) s.sortNothing else s.sortResult(r.moved, r.left),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        if (items.isEmpty()) {
            CenterMessage(Icons.Rounded.BookmarkBorder, s.folderEmpty, null, Modifier.weight(1f))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(items, key = { it.url }) { item ->
                    SavedCard(
                        item = item,
                        folderName = if (scope == ALL) saved.folders.firstOrNull { it.id == item.folderId }?.name else null,
                        comparing = item.url in compareUrls,
                        onCompare = { vm.toggleCompare(item) },
                        onAsk = { vm.askAbout(item); onAssistant() },
                        onMove = { moving = item },
                        onRemove = { vm.unsave(item.url) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
        CompareBar(compare.items.size, onCompare = onCompare, onClear = vm::clearCompare)
    }

    if (creating) NameDialog(s.folderNew, "", s.folderCreate, onConfirm = { tab = vm.createFolder(it); creating = false }, onDismiss = { creating = false })
    if (renaming && folder != null) {
        NameDialog(s.folderRename, folder.name, s.save, onConfirm = { vm.renameFolder(folder.id, it); renaming = false }, onDismiss = { renaming = false })
    }
    moving?.let { item ->
        FolderPickerSheet(
            title = s.moveTo,
            folders = saved.folders,
            current = item.folderId,
            showCurrent = true,
            onPick = { vm.moveSaved(item.url, it); moving = null },
            onCreate = { name -> vm.moveSaved(item.url, vm.createFolder(name)); moving = null },
            onDismiss = { moving = null },
        )
    }
}

@Composable
private fun FolderChip(name: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text("$name · $count", maxLines = 1) },
        shape = CircleShape,
    )
}

@Composable
private fun SavedCard(
    item: SavedItem,
    folderName: String?,
    comparing: Boolean,
    onCompare: () -> Unit,
    onAsk: () -> Unit,
    onMove: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Surface(
        onClick = { openUrl(context, item.url) },
        shape = MaterialTheme.shapes.medium,
        color = scheme.surface,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ProductThumb(item.image, 68.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(formatPrice(item.price), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(item.sourceName, scheme.primaryContainer, scheme.onPrimaryContainer)
                    ConditionBadge(item.condition)
                    if (folderName != null) Badge(folderName, scheme.surfaceVariant, scheme.onSurfaceVariant)
                }
            }
            val tint by animateColorAsState(if (comparing) scheme.primary else scheme.outline, label = "compare")
            IconButton(onClick = onCompare, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Balance, s.actionCompare, Modifier.size(20.dp), tint = tint) }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.MoreVert, null, Modifier.size(20.dp), tint = scheme.outline) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(s.actionAsk) },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                        onClick = { menu = false; onAsk() },
                    )
                    DropdownMenuItem(
                        text = { Text(s.moveTo) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                        onClick = { menu = false; onMove() },
                    )
                    DropdownMenuItem(
                        text = { Text(s.remove) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
    }
}
