package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.fieldPhotoOverlay
import net.sentinelsafeguard.app.data.api.fieldPhotoOverlayDelete
import net.sentinelsafeguard.app.data.api.fieldPhotoOverlaySave
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * PARITY-1731 (1.7.31): the photo-overlay editor — the view/edit
 * surface for b4g_photo_overlays, opened from a ticket photo's
 * Annotate action. Annotation is data over the pristine photo:
 * shapes ride normalized (0..1) coordinates and save as whole
 * overlay versions; the original photo is never modified.
 *
 * The editor places labels, circle markers, and rectangles by
 * tap. Shapes it cannot draw (freehand paths, arrows, lines —
 * e.g. drawn on web) still render, and because saving round-
 * trips the RAW shape objects, they survive a phone save
 * untouched. Shapes parse/render through Phase8bLogic.
 */
@Composable
fun PhotoOverlayDialog(
    viewModel: AppViewModel,
    photoId: Int,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var shapes by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var hasOverlay by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf("text") }
    var labelText by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(photoId) {
        try {
            bytes = viewModel.api.downloadAll("/api/app/photos/$photoId/download")
        } catch (e: Exception) {
            error = plainError(e, "The photo could not be opened. Try again.")
        }
        try {
            val r = viewModel.api.fieldPhotoOverlay(photoId)
            if (Phase3Logic.bool(r, "found") == true) {
                hasOverlay = Phase3Logic.bool(r, "hasOverlay") == true
                version = Phase3Logic.int(r, "version") ?: 0
                shapes = Phase8bLogic.overlayShapeObjects(Phase3Logic.obj(r, "overlay"))
            }
            // APP-PARITY-B3 (1.7.34): the §3.10 ride correction
            // — an unknown photo now answers 200 {ok:false,
            // found:false, message} instead of a mangled
            // refusal. found:false IS the "no overlay yet"
            // state: the editor opens empty, exactly as the
            // web treats it — never as a load error.
        } catch (e: Exception) {
            error = plainError(e, "The annotation could not be loaded. Try again.")
        }
    }

    val bitmap = remember(bytes) { bytes?.let { decodeForDisplay(it) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.parity_overlay_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (bitmap != null) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Ticket photo",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Canvas(
                            Modifier
                                .matchParentSize()
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(mode, labelText) {
                                    detectTapGestures { offset ->
                                        if (canvasSize.width > 0 && canvasSize.height > 0) {
                                            val nx = offset.x / canvasSize.width
                                            val ny = offset.y / canvasSize.height
                                            if (mode == "text" && labelText.isBlank()) {
                                                notice = "Type the label first, then tap the photo."
                                            } else {
                                                shapes = shapes + Phase8bLogic.overlayNewShape(
                                                    mode, nx.toDouble(), ny.toDouble(), labelText,
                                                )
                                                notice = null
                                            }
                                        }
                                    }
                                },
                        ) {
                            val w = size.width
                            val h = size.height
                            shapes.forEach { raw ->
                                val shape = Phase8bLogic.overlayShape(raw)
                                    ?: return@forEach
                                val color = overlayColor(shape.color)
                                when (shape.type) {
                                    "rect" -> drawRect(
                                        color = color,
                                        topLeft = Offset(
                                            (shape.x * w).toFloat(), (shape.y * h).toFloat(),
                                        ),
                                        size = Size(
                                            (shape.w * w).toFloat(), (shape.h * h).toFloat(),
                                        ),
                                        style = Stroke(width = 3f),
                                    )
                                    "circle" -> drawCircle(
                                        color = color,
                                        radius = (shape.r * w).toFloat(),
                                        center = Offset(
                                            (shape.x * w).toFloat(), (shape.y * h).toFloat(),
                                        ),
                                        style = Stroke(width = 3f),
                                    )
                                    "line", "arrow" -> drawLine(
                                        color = color,
                                        start = Offset(
                                            (shape.x * w).toFloat(), (shape.y * h).toFloat(),
                                        ),
                                        end = Offset(
                                            (shape.x2 * w).toFloat(), (shape.y2 * h).toFloat(),
                                        ),
                                        strokeWidth = 3f,
                                    )
                                    "path" -> if (shape.points.size > 1) {
                                        val path = Path()
                                        shape.points.forEachIndexed { i, point ->
                                            val px = (point.first * w).toFloat()
                                            val py = (point.second * h).toFloat()
                                            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                        }
                                        drawPath(path, color, style = Stroke(width = 3f))
                                    }
                                    "text" -> drawContext.canvas.nativeCanvas.drawText(
                                        shape.text,
                                        (shape.x * w).toFloat(),
                                        (shape.y * h).toFloat(),
                                        android.graphics.Paint().apply {
                                            this.color = overlayColorInt(shape.color)
                                            textSize = w * 0.045f
                                            isAntiAlias = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else if (error == null) {
                    Text("Loading…", color = SentinelMuted)
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    listOf(
                        "text" to stringResource(R.string.parity_overlay_mode_label),
                        "circle" to stringResource(R.string.parity_overlay_mode_circle),
                        "rect" to stringResource(R.string.parity_overlay_mode_rect),
                    ).forEach { (value, label) ->
                        if (mode == value) {
                            Button(onClick = { mode = value }) { Text(label) }
                        } else {
                            OutlinedButton(onClick = { mode = value }) { Text(label) }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                }
                if (mode == "text") {
                    TextFieldRow(
                        stringResource(R.string.parity_overlay_label_field),
                        labelText, { labelText = it },
                    )
                }
                Text(
                    stringResource(R.string.parity_overlay_hint),
                    color = SentinelMuted, style = MaterialTheme.typography.bodySmall,
                )
                if (hasOverlay) {
                    Text(
                        stringResource(R.string.parity_overlay_version, version),
                        color = SentinelMuted, style = MaterialTheme.typography.bodySmall,
                    )
                }
                shapes.forEachIndexed { index, raw ->
                    Row {
                        Text(
                            Phase8bLogic.overlayShapeLabel(raw),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = {
                            shapes = shapes.filterIndexed { i, _ -> i != index }
                        }) { Text(stringResource(R.string.parity_overlay_remove_shape)) }
                    }
                }
                if (hasOverlay) {
                    TextButton(onClick = { confirmRemove = true }) {
                        Text(stringResource(R.string.parity_overlay_remove))
                    }
                }
                if (notice != null) Text(notice!!)
                ActionErrorText(error)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val r = viewModel.api.fieldPhotoOverlaySave(
                                photoId, Phase8bLogic.overlaySaveBody(shapes),
                            )
                            notice = Phase3Logic.str(r, "message")
                                .ifBlank { "Annotation saved." }
                            version = Phase3Logic.int(r, "version") ?: version
                            hasOverlay = true
                            error = null
                        } catch (e: Exception) {
                            error = plainError(
                                e, "The annotation could not be saved. Try again.",
                            )
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(stringResource(R.string.parity_overlay_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
    if (confirmRemove) {
        ConfirmGate(
            title = stringResource(R.string.parity_overlay_remove_title),
            body = stringResource(R.string.parity_overlay_remove_body),
            confirmLabel = stringResource(R.string.parity_overlay_remove),
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                scope.launch {
                    try {
                        val r = viewModel.api.fieldPhotoOverlayDelete(photoId)
                        notice = Phase3Logic.str(r, "message")
                            .ifBlank { "Annotation removed." }
                        shapes = emptyList()
                        hasOverlay = false
                        version = 0
                        error = null
                    } catch (e: Exception) {
                        error = plainError(
                            e, "The annotation could not be removed. Try again.",
                        )
                    }
                }
            },
        )
    }
}

private fun overlayColorInt(hex: String): Int = try {
    android.graphics.Color.parseColor(hex)
} catch (e: Exception) {
    android.graphics.Color.parseColor(Phase8bLogic.OVERLAY_COLOR)
}

private fun overlayColor(hex: String): Color = Color(overlayColorInt(hex))
