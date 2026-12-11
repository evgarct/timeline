package com.evgarct.form.ui.nutrition.capture

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.data.models.MealPhotoBatch
import com.evgarct.form.data.models.MealPhotoItem
import com.evgarct.form.data.models.MealType
import com.evgarct.form.ui.nutrition.components.FormModalSheet
import java.time.Instant
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealPhotoViewerSheet(
    mealType: MealType,
    batches: List<MealPhotoBatch>,
    onToggleIncludeInPdf: (batchId: String, photoId: String, includeInPdf: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val apiClient = FormApp.instance.apiClient
    val authedLoader = remember(context) {
        ImageLoader.Builder(context)
            .okHttpClient(apiClient.okHttpClient)
            .build()
    }

    val photoPairs: List<Pair<MealPhotoBatch, MealPhotoItem>> = remember(batches) {
        batches.flatMap { batch -> batch.photos.map { photo -> batch to photo } }
    }

    val minDaysLeft = remember(batches) {
        batches.mapNotNull { batch ->
            runCatching {
                val exp = Instant.parse(batch.expiresAt)
                ChronoUnit.DAYS.between(Instant.now(), exp).coerceAtLeast(1)
            }.getOrNull()
        }.minOrNull()?.toInt() ?: 7
    }

    FormModalSheet(
        onDismissRequest = onDismiss,
        title = "${stringResource(captureMealLabelRes(mealType))} · ${stringResource(R.string.food_capture_viewer_title)}"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.food_capture_meal_photos_badge, photoPairs.size),
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Text(
                        text = stringResource(R.string.food_capture_expires_in_days, minDaysLeft),
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(photoPairs, key = { (_, p) -> p.id }) { (batch, photo) ->
                    val fullUrl = apiClient.baseUrl.trimEnd('/') + photo.url
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.82f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.surfaceContainerHigh)
                    ) {
                        AsyncImage(
                            model = fullUrl,
                            imageLoader = authedLoader,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xCC0A0908))
                                    )
                                )
                                .padding(8.dp)
                        ) {
                            Surface(
                                onClick = {
                                    onToggleIncludeInPdf(batch.id, photo.id, !photo.includeInPdf)
                                },
                                shape = CircleShape,
                                color = if (photo.includeInPdf) {
                                    colorScheme.primaryContainer
                                } else {
                                    Color(0xD91C1A16)
                                }
                            ) {
                                Text(
                                    text = if (photo.includeInPdf) {
                                        stringResource(R.string.food_capture_in_pdf)
                                    } else {
                                        stringResource(R.string.food_capture_agent_only)
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (photo.includeInPdf) {
                                        colorScheme.onPrimaryContainer
                                    } else {
                                        Color(0xCCA8A196)
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
