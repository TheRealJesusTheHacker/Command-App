package net.sentinelsafeguard.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.ProductBuild
import net.sentinelsafeguard.app.data.ProductsCatalog
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelOutline

/**
 * PRODUCTS-179: the public download catalog, native — the
 * Downloads cards of sentinelsafeguard.net/products carried in
 * the app (both shells; the catalog is public information).
 * Data is baked into [ProductsCatalog] (one structured file);
 * this screen renders it and nothing else — no fetch, no
 * WebView, no in-app download: each build's Download action
 * opens its public URL EXTERNALLY via ACTION_VIEW, gated
 * through [ProductsCatalog.openableUrl] (https, estate host
 * only), exactly the AUDIT-171 M-05 discipline. The header
 * action opens the /products page itself, the same way.
 */
@Composable
fun ProductsScreen(nav: NavController) {
    val context = LocalContext.current
    val tick = rememberHapticTick()
    Column(Modifier.fillMaxSize()) {
        MirrorHeader(
            title = stringResource(R.string.products_title),
            subtitle = stringResource(R.string.products_subtitle),
            actions = {
                TextButton(
                    onClick = {
                        tick()
                        openProductsUrl(context, ProductsCatalog.PAGE_URL)
                    },
                ) {
                    Text(stringResource(R.string.products_open_page))
                }
            },
        )
        // Entrance stagger index per build, by catalog order.
        val entranceIndex = ProductsCatalog.allBuilds()
            .mapIndexed { index, (_, build) -> build.url to index }
            .toMap()
        LazyColumn(Modifier.fillMaxSize()) {
            ProductsCatalog.PRODUCTS.forEach { product ->
                item(key = "products_head_${product.id}") {
                    SectionHeader(product.name)
                    Text(
                        product.blurb,
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                }
                product.builds.forEach { build ->
                    item(key = "products_build_${product.id}_${build.platform}") {
                        ProductBuildRow(
                            build = build,
                            entranceIndex = entranceIndex[build.url] ?: 0,
                            onDownload = {
                                tick()
                                openProductsUrl(context, build.url)
                            },
                        )
                    }
                }
            }
            item(key = "products_footer") {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.products_footer),
                    color = SentinelMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** One published build: platform, the page's meta line
 *  (Version · format · size), the shortened SHA-256, and the
 *  external Download action. Card language matches ItemRow —
 *  the depth brush, the top highlight, the outline. */
@Composable
private fun ProductBuildRow(
    build: ProductBuild,
    entranceIndex: Int,
    onDownload: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
        border = BorderStroke(1.dp, SentinelOutline),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .listEntrance(entranceIndex),
    ) {
        Box(Modifier.background(sentinelCardBrush())) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        build.platform,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            R.string.products_build_meta,
                            build.version,
                            build.format,
                            ProductsCatalog.formatSize(build.sizeBytes),
                        ),
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(
                            R.string.products_sha_line,
                            ProductsCatalog.shortSha(build.sha256),
                        ),
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(onClick = onDownload) {
                    Text(stringResource(R.string.products_download))
                }
            }
            Box(Modifier.align(Alignment.TopCenter)) { CardTopHighlight() }
        }
    }
}

/** Opens a catalog URL in the device's browser — never inside
 *  the app. A URL the gate refuses (not https, not the estate
 *  host) simply does not open; the URL stays readable on the
 *  products page via the header action. */
private fun openProductsUrl(context: Context, url: String) {
    val openable = ProductsCatalog.openableUrl(url) ?: return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(openable)))
    } catch (ignored: Exception) {
        // No browser able to take it — the catalog stays on screen.
    }
}
