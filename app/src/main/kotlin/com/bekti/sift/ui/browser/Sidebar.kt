package com.bekti.sift.ui.browser

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bekti.sift.R
import com.bekti.sift.data.Bookmark
import com.bekti.sift.source.Location

/** A place in the sidebar: a storage volume of this device, or a network share. It opens at [root]. */
data class SourceEntry(val root: Location, val label: String, @param:DrawableRes val icon: Int, val network: Boolean)

/** The sources: this device's volumes, then the network shares, then the bookmarks. Shown inside a drawer sheet. */
@Composable
fun SidebarContent(
    sources: List<SourceEntry>,
    bookmarks: List<Bookmark>,
    current: Location,
    onOpen: (Location) -> Unit
) {
    val atBookmark = bookmarks.any { it.location == current }
    // Scrolls when there are more shares and bookmarks than fit.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp)
        )
        for ((network, entries) in sources.groupBy { it.network }.toSortedMap()) {
            SectionHeader(stringResource(if (network) R.string.network else R.string.this_device))
            for (entry in entries) {
                NavigationDrawerItem(
                    label = { Text(entry.label) },
                    icon = { Icon(painterResource(entry.icon), null) },
                    selected = !atBookmark && entry.root.source == current.source,
                    onClick = { onOpen(entry.root) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
            }
        }
        if (bookmarks.isNotEmpty()) {
            SectionHeader(stringResource(R.string.bookmarks))
            for (bookmark in bookmarks) {
                NavigationDrawerItem(
                    label = { Text(bookmark.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(painterResource(R.drawable.ic_bookmark), null) },
                    selected = bookmark.location == current,
                    onClick = { onOpen(bookmark.location) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp)
    )
}
