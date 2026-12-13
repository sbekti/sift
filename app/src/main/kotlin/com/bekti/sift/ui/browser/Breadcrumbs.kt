package com.bekti.sift.ui.browser

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.bekti.sift.R
import com.bekti.sift.source.Location

/** The path from the source's root to [location]. Tapping a part opens that folder. */
@Composable
fun Breadcrumbs(rootLabel: String, location: Location, onOpen: (Location) -> Unit, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    // The current folder is the part that matters, so long paths show their end.
    LaunchedEffect(location, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        Crumb(rootLabel) { onOpen(location.copy(path = "")) }
        var path = ""
        for (name in location.path.split('/').filter { it.isNotEmpty() }) {
            path += "$name/"
            val target = location.copy(path = path)
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Crumb(name) { onOpen(target) }
        }
    }
}

@Composable
private fun Crumb(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, maxLines = 1) }
}
