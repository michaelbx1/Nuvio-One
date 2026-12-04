package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

@Composable
internal fun MobileHomeContent(
    uiState: HomeUiState,
    onDetail: (String, String, String) -> Unit,
    onResume: (ContinueWatchingItem) -> Unit,
    onLoadCatalog: (String) -> Unit,
    onRetry: () -> Unit
) {
    val hero = uiState.heroItems.take(8)
    val watching = (uiState.continueWatchingItems + uiState.onDemandContinueWatchingItems + uiState.youtubeContinueWatchingItems)
    LazyColumn(
        Modifier.fillMaxSize().background(Color(0xFF101010)),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        if (uiState.heroSectionEnabled && hero.isNotEmpty()) item {
            val pager = rememberPagerState(pageCount = { hero.size })
            Column {
                HorizontalPager(state = pager) { index ->
                    val meta = hero[index]
                    Box(Modifier.fillMaxWidth().height(330.dp).clickable(role = Role.Button) {
                        val source = meta.sourceAddonBaseUrl ?: uiState.catalogRows.firstOrNull { row ->
                            row.items.any { it.id == meta.id && it.apiType == meta.apiType }
                        }?.addonBaseUrl.orEmpty()
                        onDetail(meta.id, meta.apiType, source)
                    }) {
                        AsyncImage(model = meta.backdropUrl, contentDescription = meta.name,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF101010)))))
                        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                            Text(meta.name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Text(listOfNotNull(meta.apiType, meta.runtime, meta.releaseInfo, meta.imdbRating?.let { "IMDb $it" }).joinToString(" • "),
                                color = Color.LightGray, fontSize = 13.sp)
                            Text(meta.description.orEmpty(), color = Color.LightGray, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    repeat(hero.size) { i -> Box(Modifier.size(if (pager.currentPage == i) 20.dp else 7.dp, 7.dp)
                        .clip(RoundedCornerShape(8.dp)).background(if (pager.currentPage == i) Color.White else Color.Gray)) }
                }
            }
        }
        if (uiState.continueWatchingEnabled && watching.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MobileSectionTitle("Continue Watching")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(watching) { entry ->
                        val name = when(entry) {
                            is ContinueWatchingItem.InProgress -> entry.progress.name
                            is ContinueWatchingItem.NextUp -> entry.info.name
                        }
                        val image = when(entry) {
                            is ContinueWatchingItem.InProgress -> entry.episodeThumbnail ?: entry.progress.backdrop ?: entry.progress.poster
                            is ContinueWatchingItem.NextUp -> entry.info.thumbnail ?: entry.info.backdrop ?: entry.info.poster
                        }
                        Box(Modifier.width(240.dp).height(140.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color.DarkGray).clickable(role = Role.Button) { onResume(entry) }) {
                            AsyncImage(model = image, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
                            Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                                Text(name, color = Color.White, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (entry is ContinueWatchingItem.InProgress) {
                                    Box(Modifier.fillMaxWidth().height(4.dp).background(Color.Gray)) {
                                        Box(Modifier.fillMaxWidth(entry.progress.progressPercentage).height(4.dp).background(Color.White))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        items(uiState.catalogRows.filter { it.items.isNotEmpty() }) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MobileSectionTitle(row.catalogName)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(row.items) { meta ->
                        Column(Modifier.width(118.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) {
                            onDetail(meta.id, meta.apiType, row.addonBaseUrl)
                        }) {
                            AsyncImage(model = meta.poster ?: meta.backdropUrl, contentDescription = meta.name,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(177.dp)
                                    .clip(RoundedCornerShape(10.dp)).background(Color.DarkGray))
                            Text(meta.name, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        items(uiState.homeRows.filterIsInstance<HomeRow.PlaceholderCatalog>()) { placeholder ->
            LaunchedEffect(placeholder.catalogKey) { onLoadCatalog(placeholder.catalogKey) }
            MobileSectionTitle(placeholder.displayTitle)
        }
        if (hero.isEmpty() && watching.isEmpty() && uiState.catalogRows.none { it.items.isNotEmpty() }) item {
            Text(if (uiState.isLoading) "Loading…" else uiState.error ?: "No content available. Check your add-ons.",
                color = Color.LightGray, modifier = Modifier.padding(20.dp).clickable { onRetry() })
        }
    }
}

@Composable
private fun MobileSectionTitle(title: String) {
    Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
}
