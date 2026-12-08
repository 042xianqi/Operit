package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.highlight.EditorHighlightStyle
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.highlight.EditorHighlightFiles
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.highlight.EditorResolvedHighlightStyle
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.highlight.EditorHighlightRendering

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.folding.EditorFoldRegion
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.folding.editorFoldsToReveal
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.folding.scanEditorFoldRegions
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion.EditorEdgeBounceController
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion.EditorCaretBlinkController
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.overview.EditorDiagnosticOverviewMarker
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.overview.editorDiagnosticOverviewMarkers
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorSmartHomeOffset
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorPageRowCount
import android.animation.ValueAnimator
import com.ai.assistance.operit.R
import com.ai.assistance.operit.ui.common.oktoast.OKToast
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Typeface
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.graphics.toArgb
import com.ai.assistance.operit.util.logging.AppLogger
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItem
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionProvider
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionProviderFactory
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.theme.EditorTheme
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.theme.DarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

interface EditorCompletionCallback {
    fun showCompletions(items: List<CompletionItem>, prefix: String)
    fun hideCompletions()
    fun isCompletionVisible(): Boolean
    fun selectCompletion(index: Int) {}
}

enum class EditorKeyCommand {
    SAVE,
    SAVE_AS,
    CLOSE,
    FIND,
    ESCAPE
}

class CanvasCodeEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SurfaceView(context, attrs, defStyleAttr), SurfaceHolder.Callback {

    companion object {
        private const val MIN_SCALE = 0.5f
        private const val MAX_SCALE = 3.0f
        private const val DEFAULT_TEXT_SIZE_SP = 14f
        private const val TAB_SPACES = 4
    }

    private enum class DragHandle {
        NONE,
        START,
        END
    }

    private data class HandleCenters(
        val start: PointF,
        val end: PointF
    )

    private val density = resources.displayMetrics.density
    private val renderSignal = Object()
    private val scroller = OverScroller(context)
    private val scrollIndicator = EditorScrollIndicator()
    private val viewConfig = ViewConfiguration.get(context)
    private val clipboardManager: ClipboardManager? =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    private val inputMethodManager: InputMethodManager? =
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager

    private val backgroundPaint = Paint().apply { style = Paint.Style.FILL }
    private val gutterPaint = Paint().apply { style = Paint.Style.FILL }
    private val gutterBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val indentGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val lineNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
        textAlign = Paint.Align.RIGHT
    }
    private val activeLineNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
        textAlign = Paint.Align.RIGHT
    }
    private val activeGutterLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val gutterAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
        color = Color.WHITE
    }
    private val systemGlyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
        color = Color.WHITE
        typeface = Typeface.DEFAULT
    }
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val currentLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val scrollIndicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val composingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.5f
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.4f
    }

    private val horizontalPaddingPx = density * 12f
    private val verticalPaddingPx = density * 10f
    private val gutterAccentWidthPx = max(2f, density * 2f)
    private val cursorWidthPx = max(2f, density * 2f)
    private val handleRadiusPx = density * 10f
    private val touchSlop = viewConfig.scaledTouchSlop.toFloat()
    private val minFlingVelocity = viewConfig.scaledMinimumFlingVelocity.toFloat()
    private val maxFlingVelocity = viewConfig.scaledMaximumFlingVelocity.toFloat()

    private var theme: EditorTheme = DarkTheme
    private var metrics = EditorMetrics(textPaint, spToPx(DEFAULT_TEXT_SIZE_SP))
    private var document = EditorDocument()
    private var boundSession: EditorSession? = null
    private var options = EditorSettings()
    private var fontSizeListener: ((Float) -> Unit)? = null
    private var highlighter = EditorSyntaxHighlighter(context.applicationContext.assets, "text", configurationDirectory = EditorHighlightFiles.directory(context.applicationContext), onFailure = { text, language, failure ->
        if (text.version == document.version && text.owner === document.snapshot().owner) {
            highlightSnapshot = HighlightSnapshot(text, null)
            bracketHighlight = null
            clearFolding()
            updateBracketMatching()
            AppLogger.e("WorkspaceEditor", "语法高亮失败: $language", failure)
            val reason = (failure.localizedMessage ?: failure.javaClass.simpleName).take(300)
            OKToast.error(context, context.getString(R.string.workspace_editor_highlight_failed, language, reason), OKToast.LENGTH_LONG).show()
            requestRender()
        }
    }) { snapshot ->
        if (snapshot.version == document.version && snapshot.text.owner === document.snapshot().owner) {
            highlightSnapshot = snapshot
            bracketHighlight = snapshot
            updateFoldRegions(snapshot)
            updateBracketMatching()
            requestRender()
        }
    }
    @Volatile private var highlightSnapshot = HighlightSnapshot(document.snapshot(), null)
    private var completionProvider: CompletionProvider = CompletionProviderFactory.getProvider("text")
    private var completionCallback: EditorCompletionCallback? = null
    private var customCompletionProvider: CompletionProvider? = null
    private val assistanceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var completionJob: Job? = null
    private var completionRequest: Triple<Any, Int, Int>? = null
    private var completionItems = emptyList<CompletionItem>()
    private var selectedCompletion = 0
    private var completionEnterKeyCode: Int? = null
    private data class BracketRequest(val owner: Any, val version: Int, val cursor: Int, val rules: EditorTextMateRules?)
    private data class BracketSnapshot(val request: BracketRequest, val match: EditorBracketMatch)
    private var foldScanJob: Job? = null
    private var foldScanRequest: HighlightSnapshot? = null
    @Volatile private var foldRegions = emptyList<EditorFoldRegion>()
    @Volatile private var collapsedRegions = emptyList<EditorFoldRegion>()
    private var foldControlRegions = emptyList<EditorFoldRegion>()
    private data class FoldDrawing(
        val layout: EditorVisualLayout,
        val controls: List<EditorFoldRegion>,
        val controlsByRow: Map<Int, EditorFoldRegion>,
        val placeholdersByRow: Map<Int, EditorFoldRegion>,
    )
    @Volatile private var foldDrawing: FoldDrawing? = null
    // 折叠箭头与行号共用侧栏，40 dp 是整体最小宽度，不再额外叠加一列。
    private val minimumGutterWidthPx = density * 40f
    private val foldIndicatorWidthPx = density * 12f
    private val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val overviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 239, 83, 80) }
    private val edgeBounce = EditorEdgeBounceController(this, density * 36f) {
        notifyDiagnostic()
        requestRender()
    }
    private var bracketJob: Job? = null
    private var bracketHighlight: HighlightSnapshot? = null
    private var highlightFileName = ""
    private var bracketRequest: BracketRequest? = null
    @Volatile private var bracketSnapshot: BracketSnapshot? = null
    private val bracketFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bracketBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val unmatchedBracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(80, 239, 83, 80) }
    @Volatile private var diagnostics = emptyList<EditorDiagnostic>()
    private var diagnosticSnapshot: EditorDiagnosticSnapshot? = null
    private data class DiagnosticDrawing(
        val source: EditorTextSnapshot,
        val language: String,
        val items: List<EditorDiagnostic>,
        val errorLines: List<Int>,
        val markers: List<EditorDiagnosticOverviewMarker>,
    )
    @Volatile private var diagnosticDrawing: DiagnosticDrawing? = null
    private var diagnosticListener: ((EditorDiagnostic?) -> Unit)? = null
    private var popupAnchorListener: (() -> Unit)? = null
    private val diagnosticPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.4f
        color = Color.rgb(239, 83, 80)
    }
    private var keyCommandListener: ((EditorKeyCommand) -> Boolean)? = null
    private var currentLanguage = "text"
    private var currentScale = 1f
    private var wordWrap = true
    @Volatile private var visualSnapshot = EditorVisualLayout("", Int.MAX_VALUE, -1)
    private var showLineNumbers = true
    private var completionEnabled = true
    private var readOnly = false
    @Volatile private var searchRanges: List<IntRange> = emptyList()
    @Volatile private var activeSearchMatch = -1
    private val searchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var scrollOffsetX = 0f
    private var scrollOffsetY = 0f
    private var viewportBottomPaddingPx = 0f
    private var isReleased = false
    @Volatile private var isDirty = true
    private var renderThread: RenderThread? = null
    private var completionPrefix = ""
    private data class CaretAnchor(val owner: Any, val version: Int, val start: Int, val end: Int)
    private data class ImeSelection(val start: Int, val end: Int, val composingStart: Int, val composingEnd: Int)
    private var caretAnchor: CaretAnchor? = null
    private var lastImeSelection: ImeSelection? = null
    private val caretBlink = EditorCaretBlinkController(
        schedule = { runnable, delayMs -> postDelayed(runnable, delayMs) },
        cancel = { runnable -> removeCallbacks(runnable) },
        onVisibilityChanged = { requestRender() },
    )
    private var preferredColumnCells: Int? = null
    private var editorTypeface: Typeface = Typeface.MONOSPACE

    private var hostActive = true
    private val pressedModifierKeys = mutableSetOf<Int>()
    private var selectionMenuVisible = false
    private var selectionMenuListener: ((EditorSelectionMenuState?) -> Unit)? = null
    private var activeDragHandle = DragHandle.NONE
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var hasMovedBeyondTouchSlop = false
    private var hadMultiTouch = false
    private var longPressSelectionStarted = false
    private var doubleTapSelectionStarted = false
    private var isScaling = false

    private var textChangedListener: ((EditorTextSnapshot) -> Unit)? = null
    @Volatile private var highlightRendering = EditorHighlightRendering(DarkTheme)
    @Volatile private var editorStyleTypefaces = Array(4) { Typeface.create(Typeface.MONOSPACE, it) }
    @Volatile private var systemStyleTypefaces = Array(4) { Typeface.create(Typeface.DEFAULT, it) }
    private var cachedGutterWidth = 0f
    private var cachedGutterDigits = -1
    private var cachedGutterTextSize = -1f

    private val scaleGestureDetector =
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    edgeBounce.cancel()
                    dismissSelectionMenu()
                    isScaling = true
                    if (!scroller.isFinished) {
                        scroller.forceFinished(true)
                    }
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    applyScale(detector.scaleFactor, detector.focusX, detector.focusY)
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    if (options.pinchZoom) fontSizeListener?.invoke((options.fontSize * currentScale).coerceIn(8f, 40f))
                    isScaling = false
                }
            }
        )

    private val gestureDetector =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float
                ): Boolean {
                    if (isScaling || activeDragHandle != DragHandle.NONE) {
                        return false
                    }
                    dismissSelectionMenu()
                    applyScroll(distanceX, distanceY)
                    return true
                }

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    if (isScaling || activeDragHandle != DragHandle.NONE) {
                        return false
                    }
                    startFling(velocityX, velocityY)
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (isScaling) {
                        return
                    }
                    longPressSelectionStarted = true
                    val offset = screenToOffset(e.x, e.y)
                    // 行内空白在本行选择，真正空行及正文行尾之外仍提供插入菜单。
                    val line = document.getLineForOffset(offset)
                    if (document.getLineText(line).isNotBlank() && offset == document.getLineEnd(line) && e.x > offsetToPoint(offset).x) document.collapseSelection(offset)
                    else document.selectWordAt(offset)
                    ensureCursorVisible()
                    notifySelectionChanged()
                    showSelectionMenu()
                    requestRender()
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    doubleTapSelectionStarted = true
                    if (isScaling) {
                        return false
                    }
                    val offset = screenToOffset(e.x, e.y)
                    document.selectWordAt(offset)
                    ensureCursorVisible()
                    notifySelectionChanged()
                    showSelectionMenu()
                    requestRender()
                    return true
                }
            }
        )

    // Steps the fling on the main thread, one Choreographer frame at a time. OverScroller is a
    // UI-thread helper: it is not thread-safe, and some OEM frameworks (e.g. HONOR) call
    // Choreographer.getInstance() inside computeScrollOffset(), which throws
    // "The current thread must have a looper!" when it runs on the render thread (#798).
    // The render thread only draws whatever scroll offsets this runnable publishes.
    private val flingRunnable = object : Runnable {
        override fun run() {
            if (!scroller.computeScrollOffset()) {
                return
            }
            setScrollOffsets(scroller.currX.toFloat(), scroller.currY.toFloat(), indicateScroll = true)
            postOnAnimation(this)
        }
    }

    // 静止期间只保留一次延迟回调，渐隐阶段才逐帧重绘。
    private val scrollIndicatorFadeRunnable = object : Runnable {
        override fun run() {
            if (isReleased || !isAttachedToWindow || !holder.surface.isValid) return
            requestRender()
            if (scrollIndicator.alphaAt(SystemClock.uptimeMillis()) > 0f) postOnAnimation(this)
        }
    }

    private fun showScrollIndicator() {
        if (isReleased || !isAttachedToWindow || !holder.surface.isValid) return
        scrollIndicator.onScroll(SystemClock.uptimeMillis())
        removeCallbacks(scrollIndicatorFadeRunnable)
        postDelayed(scrollIndicatorFadeRunnable, EditorScrollIndicator.IDLE_DELAY_MILLIS)
    }

    private fun hideScrollIndicator() {
        removeCallbacks(scrollIndicatorFadeRunnable)
        scrollIndicator.reset()
    }

    init {
        setZOrderOnTop(false)
        setZOrderMediaOverlay(false)
        holder.setFormat(PixelFormat.OPAQUE)
        holder.addCallback(this)
        setWillNotDraw(false)
        isFocusable = true
        isFocusableInTouchMode = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        editorTypeface = loadEditorTypeface()
        refreshPaints()
        requestHighlight()
    }

    fun release() {
        if (isReleased) {
            return
        }
        pressedModifierKeys.clear()
        caretBlink.dispose()
        clearFolding()
        edgeBounce.dispose()
        document.cancelBraceCompletion()
        document.finishComposingText()
        textChangedListener?.invoke(document.snapshot())
        saveViewport()
        clearBracketMatching()
        bracketHighlight = null
        isReleased = true
        hideScrollIndicator()
        completionEnterKeyCode = null
        fontSizeListener = null
        removeCallbacks(flingRunnable)
        stopRenderThread()
        dismissSelectionMenu()
        selectionMenuListener = null
        textChangedListener = null
        completionCallback = null
        diagnosticListener = null
        popupAnchorListener = null
        assistanceScope.cancel()
        highlighter.release()
    }

    fun bindSession(session: EditorSession) {
        if (boundSession === session) return
        pressedModifierKeys.clear()
        hideScrollIndicator()
        lastImeSelection = null
        caretAnchor = null
        completionEnterKeyCode = null
        clearFolding()
        edgeBounce.cancel()
        dismissSelectionMenu()
        scroller.forceFinished(true)
        removeCallbacks(flingRunnable)
        saveViewport()
        document.cancelBraceCompletion()
        clearBracketMatching()
        bracketHighlight = null
        boundSession = session
        hideCompletions()
        completionRequest = null
        diagnostics = emptyList()
        diagnosticDrawing = null
        diagnosticSnapshot = null
        document = session.document
        document.cancelBraceCompletion()
        highlightSnapshot = HighlightSnapshot(document.snapshot(), null)
        scrollOffsetX = session.scrollX
        scrollOffsetY = session.scrollY
        currentScale = session.scale
        visualSnapshot = EditorVisualLayout("", Int.MAX_VALUE, -1)
        refreshPaints()
        requestHighlight(force = true)
        notifySelectionChanged()
        requestRender()
    }

    private fun saveViewport() {
        boundSession?.let { it.scrollX = scrollOffsetX; it.scrollY = scrollOffsetY; it.scale = currentScale }
    }

    fun setEditorSettings(settings: EditorSettings) {
        if (options == settings) { boundSession?.appliedFontSize = settings.fontSize; return }
        if (boundSession?.appliedFontSize != settings.fontSize) currentScale = 1f
        boundSession?.appliedFontSize = settings.fontSize
        edgeBounce.cancel()
        options = settings
        preferredColumnCells = null
        scroller.forceFinished(true)
        document.tabWidth = settings.indentWidth
        showLineNumbers = settings.lineNumbers
        wordWrap = settings.wordWrap
        refreshPaints()
        clampScrollOffsets()
        requestRender()
    }

    fun setFontSizeListener(listener: ((Float) -> Unit)?) { fontSizeListener = listener }

    fun performEditorAction(action: EditorAction) {
        if (!hostActive || isReleased) return
        document.finishComposingText()
        if (action == EditorAction.SELECT_ALL) {
            document.selectAll(); notifySelectionChanged(); showSelectionMenu(); requestRender(); return
        }
        if (action == EditorAction.COPY_LINE) {
            clipboardManager?.setPrimaryClip(ClipData.newPlainText("", document.selectedLinesText())); return
        }
        if (readOnly) return
        val changed = when (action) {
            EditorAction.CUT_LINE -> {
                clipboardManager?.setPrimaryClip(ClipData.newPlainText("", document.selectedLinesText()))
                document.editLines(action, options.indent)
            }
            EditorAction.UPPERCASE -> document.changeSelectionCase(true)
            EditorAction.LOWERCASE -> document.changeSelectionCase(false)
            EditorAction.UNINDENT -> document.unindentSelection(options.indentWidth)
            EditorAction.MOVE_LINES_UP -> document.moveSelectedLines(-1)
            EditorAction.MOVE_LINES_DOWN -> document.moveSelectedLines(1)
            EditorAction.TRIM_TRAILING_WHITESPACE -> document.trimTrailingWhitespace()
            else -> document.editLines(action, options.indent)
        }
        if (changed) onDocumentMutated() else {
            notifySelectionChanged()
            ensureCursorVisible()
            requestRender()
        }
    }

    fun replaceEditorRange(start: Int, end: Int, text: String) {
        if (!readOnly) { document.replaceRange(start, end, text); onDocumentMutated() }
    }

    fun setEditorTheme(theme: EditorTheme) {
        if (this.theme == theme) return
        this.theme = theme
        refreshPaints()
        requestRender()
    }

    fun setHighlightFileName(fileName: String) {
        if (isReleased || highlightFileName == fileName) return
        clearFolding()
        highlightFileName = fileName
        highlightSnapshot = HighlightSnapshot(document.snapshot(), null)
        bracketHighlight = null
        clearBracketMatching()
        highlighter.setFileName(fileName)
        requestRender()
    }

    fun setLanguage(language: String) {
        if (currentLanguage.equals(language, ignoreCase = true)) {
            return
        }
        clearFolding()
        currentLanguage = language
        document.cancelBraceCompletion()
        completionProvider = customCompletionProvider ?: CompletionProviderFactory.getProvider(language)
        completionRequest = null
        highlighter.setLanguage(language)
        highlightSnapshot = HighlightSnapshot(document.snapshot(), null)
        bracketHighlight = null
        clearBracketMatching()
        requestHighlight()
        requestRender()
        updateCompletion()
    }

    fun setReadOnly(readOnly: Boolean) {
        if (this.readOnly == readOnly) return
        document.cancelBraceCompletion()
        document.finishComposingText()
        this.readOnly = readOnly
        requestHighlight()
        notifySelectionChanged()
        isFocusable = !readOnly
        isFocusableInTouchMode = !readOnly
        if (readOnly) {
            hideCompletions()
            hideSoftKeyboard()
        }
    }

    fun setShowLineNumbers(showLineNumbers: Boolean) {
        if (this.showLineNumbers == showLineNumbers) return
        this.showLineNumbers = showLineNumbers
        requestRender()
    }

    fun setWordWrap(enabled: Boolean) {
        if (wordWrap == enabled) return
        edgeBounce.cancel()
        wordWrap = enabled
        preferredColumnCells = null
        scroller.forceFinished(true)
        clampScrollOffsets()
        ensureCursorVisible()
        requestRender()
    }

    /** 主线程发布不可变布局，绘制线程不会遍历正在编辑的 StringBuilder。 */
    private fun visualLayout(): EditorVisualLayout {
        if (Looper.myLooper() != Looper.getMainLooper()) return visualSnapshot
        val columns = if (wordWrap && width > 0 && metrics.charWidth > 0f) {
            ((textViewportWidth() - cursorWidthPx).coerceAtLeast(metrics.charWidth) / metrics.charWidth).toInt().coerceAtLeast(1)
        } else Int.MAX_VALUE
        val previous = visualSnapshot
        if (previous.version != document.version || previous.columns != columns || previous.wrapWords != options.wrapWords || previous.tabWidth != options.indentWidth || previous.collapsedRegions != collapsedRegions) {
            visualSnapshot = EditorVisualLayout(document.snapshot(), columns, document.version, options.wrapWords, options.indentWidth, collapsedRegions)
        }
        val layout = visualSnapshot
        val drawing = foldDrawing
        if (drawing == null || drawing.layout !== layout || drawing.controls !== foldControlRegions) {
            val visibleControls = foldControlRegions.filter { region ->
                layout.collapsedRegions.none { it != region && it.hidesOffset(region.openOffset) }
            }
            foldDrawing = FoldDrawing(layout, foldControlRegions,
                visibleControls.associateBy { layout.rowForOffset(it.openOffset) },
                layout.collapsedRegions.filter { region ->
                    layout.collapsedRegions.none { it != region && it.hidesOffset(region.openOffset) }
                }.associateBy { layout.rowForOffset(it.hiddenStart - 1) })
        }
        return layout
    }

    fun setCompletionEnabled(enabled: Boolean) {
        if (completionEnabled == enabled) return
        completionEnabled = enabled
        if (!enabled) {
            hideCompletions()
        } else {
            updateCompletion()
        }
    }

    fun setViewportBottomPadding(bottomPaddingPx: Int) {
        val resolvedPadding = bottomPaddingPx.coerceAtLeast(0).toFloat()
        if (abs(viewportBottomPaddingPx - resolvedPadding) < 0.5f) {
            return
        }
        edgeBounce.cancel()
        val followCursor = shouldFollowCursorOnViewportChange(width, height)
        viewportBottomPaddingPx = resolvedPadding
        if (followCursor) ensureCursorVisible()
        requestRender()
    }

    internal fun setOnTextChangedListener(listener: (EditorTextSnapshot) -> Unit) {
        textChangedListener = listener
    }

    fun setCompletionProvider(provider: CompletionProvider?) {
        if (customCompletionProvider === provider) return
        customCompletionProvider = provider
        completionRequest = null
        completionProvider = provider ?: CompletionProviderFactory.getProvider(currentLanguage)
        hideCompletions()
        updateCompletion()
    }

    fun setDiagnostics(snapshot: EditorDiagnosticSnapshot?) {
        if (diagnosticSnapshot === snapshot) return
        diagnosticSnapshot = snapshot
        diagnostics = if (snapshot != null && snapshot.source == document.textString()) {
            snapshot.diagnostics.filter { it.end <= document.length() }
        } else emptyList()
        val source = document.snapshot()
        val lines = diagnostics.map { source.lines.lineForOffset(it.start) + 1 }.distinct()
        diagnosticDrawing = DiagnosticDrawing(source, currentLanguage, diagnostics, lines,
            editorDiagnosticOverviewMarkers(lines, source.lines.size, width.toFloat(), height.toFloat(), density))
        notifyDiagnostic()
        requestRender()
    }

    private fun updateDiagnosticOverviewGeometry() {
        val drawing = diagnosticDrawing ?: return
        if (!ownsSnapshot(drawing.source)) { diagnosticDrawing = null; return }
        diagnosticDrawing = drawing.copy(markers = editorDiagnosticOverviewMarkers(drawing.errorLines,
            drawing.source.lines.size, width.toFloat(), height.toFloat(), density))
    }

    fun setDiagnosticListener(listener: ((EditorDiagnostic?) -> Unit)?) {
        diagnosticListener = listener
        notifyDiagnostic()
    }

    fun setPopupAnchorListener(listener: (() -> Unit)?) { popupAnchorListener = listener }
    fun hasComposingText(): Boolean = document.composingStart >= 0 && document.composingEnd > document.composingStart
    fun finishComposingText() { finishEditorComposition(); hideCompletions() }

    private fun finishEditorComposition() {
        // 无组合状态的重复结束通知不能回传选区或启动新词法任务，避免输入法通知环。
        if (!document.hasComposingRegion()) return
        document.finishComposingText()
        requestHighlight()
        notifySelectionChanged()
        completionRequest = null
        updateCompletion()
        requestRender()
    }
    fun dismissCompletions() { hideCompletions() }
    fun revealRange(start: Int, end: Int) {
        hideCompletions()
        document.setSelection(start.coerceIn(0, document.length()), end.coerceIn(0, document.length()))
        notifySelectionChanged()
        ensureCursorVisible()
        requestFocus()
        requestRender()
    }

    private fun notifyDiagnostic() {
        val point = getCursorScreenPosition()
        val visible = point.y in 0..height && point.x in 0..width
        diagnosticListener?.invoke(if (hostActive && visible && hasFocus() && hasWindowFocus() && !document.hasSelection() && !hasComposingText()) {
            diagnostics.firstOrNull { it.contains(document.selectionEnd) }
        } else null)
        popupAnchorListener?.invoke()
    }

    fun setCompletionCallback(callback: EditorCompletionCallback?) {
        completionCallback = callback
        if (callback == null) {
            hideCompletions()
        } else {
            updateCompletion()
        }
    }

    fun setKeyCommandListener(listener: ((EditorKeyCommand) -> Boolean)?) {
        keyCommandListener = listener
    }

    fun setTextContent(text: String) {
        scroller.forceFinished(true)
        removeCallbacks(flingRunnable)
        hideScrollIndicator()
        clearFolding()
        edgeBounce.cancel()
        document.setText(text, clearHistory = true)
        diagnostics = emptyList()
        diagnosticDrawing = null
        diagnosticSnapshot = null
        highlightSnapshot = HighlightSnapshot(document.snapshot(), null)
        bracketHighlight = null
        completionPrefix = ""
        preferredColumnCells = null
        scrollOffsetX = 0f
        scrollOffsetY = 0f
        dismissSelectionMenu()
        hideCompletions()
        requestHighlight(force = true)
        notifySelectionChanged()
        inputMethodManager?.restartInput(this)
        requestRender()
    }

    fun getTextContent(): String = document.textString()

    /** 行号链接按一基行号定位，等待布局完成后滚动到目标光标。 */
    fun goToLine(line: Int) {
        hideCompletions()
        val targetLine = (line - 1).coerceIn(0, document.lineCount() - 1)
        document.collapseSelection(document.getLineStart(targetLine))
        preferredColumnCells = null
        notifySelectionChanged()
        post {
            ensureCursorVisible()
            requestRender()
        }
    }

    /** 高亮更新与光标定位分开，输入时不反复抢回选区。 */
    fun setSearchMatches(matches: List<IntRange>, active: Int) {
        val valid = matches.filter { it.first in 0..document.length() && it.last < document.length() }
        if (valid == searchRanges && active == activeSearchMatch) return
        searchRanges = valid
        activeSearchMatch = active
        requestRender()
    }

    /** 初次查找与上下项导航都同步真实光标，保持搜索输入框的焦点。 */
    fun revealActiveSearchMatch() {
        edgeBounce.cancel()
        searchRanges.getOrNull(activeSearchMatch)?.let { match ->
            dismissSelectionMenu()
            document.collapseSelection(match.first)
            preferredColumnCells = null
            notifySelectionChanged()
            val line = visualLayout().rowForOffset(match.first)
            val targetX = (xForOffsetInLine(match.first) - textViewportWidth() / 3f).coerceIn(0f, maxScrollX())
            val targetY = (verticalPaddingPx + line * metrics.lineHeight - height / 3f).coerceIn(0f, maxScrollY())
            // 复用主线程帧调度；再次查找、手动触摸或切换会话都能中断定位。
            scroller.forceFinished(true)
            removeCallbacks(flingRunnable)
            if (ValueAnimator.areAnimatorsEnabled()) {
                val startX = scrollOffsetX.roundToInt()
                val startY = scrollOffsetY.roundToInt()
                scroller.startScroll(startX, startY, targetX.roundToInt() - startX, targetY.roundToInt() - startY, 220)
                postOnAnimation(flingRunnable)
            } else {
                setScrollOffsets(targetX, targetY)
            }
            requestRender()
        }
    }

    fun undo() {
        if (readOnly) return
        if (document.undo()) {
            onDocumentMutated()
        }
    }

    fun redo() {
        if (readOnly) return
        if (document.redo()) {
            onDocumentMutated()
        }
    }

    fun replaceAllText(newText: String) {
        if (readOnly) {
            return
        }
        document.replaceAllText(newText)
        onDocumentMutated()
    }

    fun insertSymbol(symbol: String) {
        if (readOnly) return
        insertTypedText(symbol)
    }

    private fun insertTypedText(text: String, finishComposition: Boolean = false) {
        val changed = document.insertTypedText(text, currentLanguage, CommentSyntaxRegistry.forLanguage(currentLanguage))
        // commitText 的最终选区与高亮请求应在组合状态结束后发布。
        if (finishComposition) document.finishComposingText()
        if (changed) onDocumentMutated() else {
            ensureCursorVisible()
            notifySelectionChanged()
            updateCompletion()
            requestRender()
        }
    }

    private fun pasteEditorText(text: String) {
        if (document.pasteText(text, options.indent, currentLanguage,
                CommentSyntaxRegistry.forLanguage(currentLanguage), options.autoIndent)) onDocumentMutated()
    }

    fun applyCompletion(item: CompletionItem): Boolean {
        if (readOnly) {
            return false
        }
        val request = completionRequest
        if (item !in completionItems || request == null || request.first !== document.snapshot().owner ||
            request.second != document.version || request.third != document.selectionEnd ||
            document.hasSelection() || hasComposingText()) { hideCompletions(); return false }
        val edit = item.edit
        if (edit != null) {
            if (!edit.matches(document.textString()) || hasComposingText()) { hideCompletions(); return false }
            val length = document.length() - (edit.end - edit.start) + item.insertText.length
            if (edit.selectionStart !in 0..length || edit.selectionEnd !in 0..length) { hideCompletions(); return false }
            document.replaceRange(edit.start, edit.end, item.insertText)
            document.setSelection(edit.selectionStart, edit.selectionEnd)
        } else {
            document.applyCompletion(completionPrefix.length, item.insertText)
        }
        completionPrefix = ""
        hideCompletions()
        onDocumentMutated()
        hideCompletions()
        return true
    }

    internal fun ownsSnapshot(snapshot: EditorTextSnapshot): Boolean =
        !isReleased && document.version == snapshot.version && document.snapshot().owner === snapshot.owner

    fun getCursorScreenPosition(): Point = offsetToPoint(document.selectionEnd)
    fun getCursorLineHeight(): Int = ceil(metrics.lineHeight).toInt()

    override fun surfaceCreated(holder: SurfaceHolder) {
        startRenderThread()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        clampScrollOffsets()
        requestRender()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        hideScrollIndicator()
        edgeBounce.cancel()
        stopRenderThread()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (isReleased) return
        // 配置重载与源码辅助共用窗口焦点回调，保留原有高亮刷新并避免重复覆写。
        if (hasWindowFocus) {
            highlighter.reloadConfiguration()
            completionRequest = null
            updateCompletion()
        } else {
            pressedModifierKeys.clear()
            completionEnterKeyCode = null
            dismissSelectionMenu()
            hideCompletions()
        }
        updateCaretBlink(restart = hasWindowFocus)
        notifyDiagnostic()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isReleased && holder.surface.isValid) {
            startRenderThread()
        }
    }

    override fun onDetachedFromWindow() {
        pressedModifierKeys.clear()
        hideScrollIndicator()
        edgeBounce.cancel()
        stopRenderThread()
        dismissSelectionMenu()
        hideCompletions()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        edgeBounce.cancel()
        val followCursor = shouldFollowCursorOnViewportChange(oldw, oldh)
        super.onSizeChanged(w, h, oldw, oldh)
        updateDiagnosticOverviewGeometry()
        clampScrollOffsets()
        if (followCursor) ensureCursorVisible()
        requestRender()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != View.VISIBLE && isAttachedToWindow) {
            pressedModifierKeys.clear()
            dismissSelectionMenu()
            hideCompletions()
            diagnosticListener?.invoke(null)
        }
        if (isAttachedToWindow) updateCaretBlink()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (gainFocus) { completionRequest = null; updateCompletion() } else {
            pressedModifierKeys.clear()
            completionEnterKeyCode = null
            dismissSelectionMenu()
            hideCompletions()
        }
        updateCaretBlink(restart = gainFocus)
        notifyDiagnostic()
    }

    override fun onCheckIsTextEditor(): Boolean = !readOnly

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        if (isReleased || !hostActive) return false
        updateModifierKeyState(event)
        // 修饰导航、行移动与翻页统一在输入法之前处理，组词期间仍由输入法接管。
        if (event.action == KeyEvent.ACTION_DOWN && !hasComposingText() && isNavigationKey(keyCode) &&
            ((!isAltPressed(event) && (isShiftPressed(event) || isCtrlPressed(event))) ||
                (isAltPressed(event) && !isCtrlPressed(event) && !isShiftPressed(event) &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) ||
                keyCode == KeyEvent.KEYCODE_PAGE_UP || keyCode == KeyEvent.KEYCODE_PAGE_DOWN)) return handleKeyEvent(event)
        if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (completionEnterKeyCode == keyCode) {
                if (event.action == KeyEvent.ACTION_UP) {
                    completionEnterKeyCode = null
                    return true
                }
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0) return true
            }
            // 普通实体回车会先交给输入法，候选应在这一入口完成接受，避免被转换为换行。
            if (event.action == KeyEvent.ACTION_DOWN && !isShiftPressed(event) && !isCtrlPressed(event) &&
                !isAltPressed(event) && !hasComposingText() && acceptSelectedCompletion()) {
                completionEnterKeyCode = keyCode
                return true
            }
        }
        return super.onKeyPreIme(keyCode, event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isReleased) {
            return false
        }
        return if (handleKeyEvent(event)) {
            true
        } else {
            super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (updateModifierKeyState(event)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isShiftPressed(event: KeyEvent): Boolean = event.isShiftPressed ||
        KeyEvent.KEYCODE_SHIFT_LEFT in pressedModifierKeys || KeyEvent.KEYCODE_SHIFT_RIGHT in pressedModifierKeys
    private fun isCtrlPressed(event: KeyEvent): Boolean = event.isCtrlPressed ||
        KeyEvent.KEYCODE_CTRL_LEFT in pressedModifierKeys || KeyEvent.KEYCODE_CTRL_RIGHT in pressedModifierKeys
    private fun isAltPressed(event: KeyEvent): Boolean = event.isAltPressed ||
        KeyEvent.KEYCODE_ALT_LEFT in pressedModifierKeys || KeyEvent.KEYCODE_ALT_RIGHT in pressedModifierKeys

    private fun isNavigationKey(code: Int): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END,
        KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> true
        else -> false
    }

    private fun updateModifierKeyState(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_CTRL_RIGHT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> Unit
            else -> return false
        }
        when (event.action) {
            KeyEvent.ACTION_DOWN -> pressedModifierKeys.add(event.keyCode)
            KeyEvent.ACTION_UP -> pressedModifierKeys.remove(event.keyCode)
        }
        return true
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo?): InputConnection {
        lastImeSelection = null
        outAttrs?.apply {
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
            initialSelStart = document.selectionStart
            initialSelEnd = document.selectionEnd
        }
        return EditorInputConnection()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> edgeBounce.onTouchDown()
            MotionEvent.ACTION_UP -> edgeBounce.release()
            MotionEvent.ACTION_CANCEL -> edgeBounce.cancel()
        }

        scaleGestureDetector.onTouchEvent(event)
        if (!isScaling) {
            gestureDetector.onTouchEvent(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                hasMovedBeyondTouchSlop = false
                hadMultiTouch = false
                longPressSelectionStarted = false
                if (!hasFocus() && !readOnly) {
                    requestFocus()
                }
                activeDragHandle = detectHandleHit(event.x, event.y)
                if (activeDragHandle != DragHandle.NONE) dismissSelectionMenu()
                if (activeDragHandle != DragHandle.NONE && !scroller.isFinished) {
                    scroller.forceFinished(true)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                hadMultiTouch = true
                hasMovedBeyondTouchSlop = true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!hasMovedBeyondTouchSlop) {
                    val dx = abs(event.x - touchDownX)
                    val dy = abs(event.y - touchDownY)
                    if (dx > touchSlop || dy > touchSlop) {
                        hasMovedBeyondTouchSlop = true
                    }
                }
                if (activeDragHandle != DragHandle.NONE) {
                    updateSelectionFromHandle(activeDragHandle, event.x, event.y)
                    notifySelectionChanged()
                    dismissSelectionMenu()
                    requestRender()
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                if (activeDragHandle != DragHandle.NONE) {
                    activeDragHandle = DragHandle.NONE
                    doubleTapSelectionStarted = false
                    showSelectionMenu()
                    notifySelectionChanged()
                    requestRender()
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }

                val isTap = !hasMovedBeyondTouchSlop && !hadMultiTouch && !isScaling
                if (isTap && !longPressSelectionStarted && !doubleTapSelectionStarted) {
                    performClick()
                    dismissSelectionMenu()
                    if (tryToggleFoldAt(event.x, event.y)) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        return true
                    }
                    val offset = screenToOffset(event.x, event.y)
                    document.collapseSelection(offset)
                    preferredColumnCells = null
                    ensureCursorVisible()
                    notifySelectionChanged()
                    hideCompletions()
                    if (!readOnly) {
                        showSoftKeyboard()
                    }
                    requestRender()
                } else if (document.hasSelection()) {
                    showSelectionMenu()
                }
                activeDragHandle = DragHandle.NONE
                hasMovedBeyondTouchSlop = false
                hadMultiTouch = false
                doubleTapSelectionStarted = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }

            MotionEvent.ACTION_CANCEL -> {
                activeDragHandle = DragHandle.NONE
                hasMovedBeyondTouchSlop = false
                hadMultiTouch = false
                doubleTapSelectionStarted = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun acceptSelectedCompletion(): Boolean {
        if (completionCallback?.isCompletionVisible() != true) return false
        val item = completionItems.getOrNull(selectedCompletion) ?: return false
        return applyCompletion(item)
    }

    private fun insertEditorNewline(acceptCompletion: Boolean = true): Boolean {
        if (readOnly) return true
        if (acceptCompletion && acceptSelectedCompletion()) return true
        document.insertNewlineWithIndent(options.autoIndent, options.indent, CommentSyntaxRegistry.forLanguage(currentLanguage))
        onDocumentMutated()
        return true
    }

    private fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!hostActive) return false
        if (updateModifierKeyState(event)) return true
        val shiftPressed = isShiftPressed(event)
        val ctrlPressed = isCtrlPressed(event)
        val altPressed = isAltPressed(event)
        if (hasComposingText() && (isNavigationKey(event.keyCode) ||
                (ctrlPressed && (event.keyCode == KeyEvent.KEYCODE_DEL || event.keyCode == KeyEvent.KEYCODE_FORWARD_DEL)))) return false
        if (altPressed && !ctrlPressed && !shiftPressed &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
            performEditorAction(if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) EditorAction.MOVE_LINES_UP else EditorAction.MOVE_LINES_DOWN)
            return true
        }
        if (!ctrlPressed && !shiftPressed && !altPressed && completionItems.isNotEmpty() && !hasComposingText()) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val delta = if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                    selectedCompletion = (selectedCompletion + delta + completionItems.size) % completionItems.size
                    completionCallback?.selectCompletion(selectedCompletion)
                    return true
                }
                KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (!shiftPressed && acceptSelectedCompletion()) return true
                }
                KeyEvent.KEYCODE_ESCAPE -> { hideCompletions(); return true }
            }
        }
        if (ctrlPressed && event.keyCode == KeyEvent.KEYCODE_SPACE) {
            completionRequest = null
            updateCompletion(force = true)
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE && !ctrlPressed) {
            if (selectionMenuVisible) { dismissSelectionMenu(); return true }
            if (keyCommandListener?.invoke(EditorKeyCommand.ESCAPE) == true) {
                return true
            }
            hideCompletions()
            dismissSelectionMenu()
            if (document.hasSelection()) {
                document.collapseSelection(document.selectionEnd)
                notifySelectionChanged()
                requestRender()
            }
            return true
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_DEL -> {
                if (readOnly) {
                    return true
                }
                if (ctrlPressed) {
                    if (document.deleteWord(backward = true)) onDocumentMutated()
                } else {
                    document.deleteBackward(CommentSyntaxRegistry.forLanguage(currentLanguage))
                    onDocumentMutated()
                }
                return true
            }

            KeyEvent.KEYCODE_FORWARD_DEL -> {
                if (readOnly) {
                    return true
                }
                if (ctrlPressed) {
                    if (document.deleteWord(backward = false)) onDocumentMutated()
                } else {
                    document.deleteForward()
                    onDocumentMutated()
                }
                return true
            }

            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (readOnly) {
                    return true
                }
                if (hasComposingText()) return false
                return insertEditorNewline(acceptCompletion = !shiftPressed && !ctrlPressed && !altPressed)
            }

            KeyEvent.KEYCODE_TAB -> {
                if (readOnly) {
                    return true
                }
                if (shiftPressed) {
                    if (document.unindentSelection(options.indentWidth)) {
                        onDocumentMutated()
                    }
                } else {
                    if (document.hasSelection()) document.editLines(EditorAction.INDENT, options.indent) else document.replaceSelection(options.indent, recordHistory = true)
                    onDocumentMutated()
                }
                return true
            }

            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveCursorHorizontal(-1, shiftPressed, byWord = ctrlPressed)
                return true
            }

            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveCursorHorizontal(1, shiftPressed, byWord = ctrlPressed)
                return true
            }

            KeyEvent.KEYCODE_DPAD_UP -> {
                if (ctrlPressed) scrollByKeyboard(-1) else moveCursorVertical(-1, shiftPressed)
                return true
            }

            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (ctrlPressed) scrollByKeyboard(1) else moveCursorVertical(1, shiftPressed)
                return true
            }

            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> {
                val direction = if (event.keyCode == KeyEvent.KEYCODE_PAGE_UP) -1 else 1
                if (ctrlPressed) scrollByKeyboard(direction * pageRowCount()) else moveCursorByPage(direction, shiftPressed)
                return true
            }

            KeyEvent.KEYCODE_MOVE_HOME -> {
                val layout = visualLayout()
                val line = layout.rowForOffset(document.selectionEnd)
                val row = layout.rows[line]
                val target = if (ctrlPressed) 0 else editorSmartHomeOffset(layout.text, row.start, row.end, document.selectionEnd)
                if (shiftPressed) {
                    document.setSelection(document.selectionStart, target)
                } else {
                    document.collapseSelection(target)
                }
                preferredColumnCells = layout.columnForOffset(target)
                ensureCursorVisible()
                notifySelectionChanged()
                updateCompletion()
                requestRender()
                return true
            }

            KeyEvent.KEYCODE_MOVE_END -> {
                val layout = visualLayout()
                val line = layout.rowForOffset(document.selectionEnd)
                val target = if (ctrlPressed) document.length() else layout.rows[line].end
                if (shiftPressed) {
                    document.setSelection(document.selectionStart, target)
                } else {
                    document.collapseSelection(target)
                }
                preferredColumnCells = layout.columnForOffset(target)
                ensureCursorVisible()
                notifySelectionChanged()
                updateCompletion()
                requestRender()
                return true
            }
        }

        if (ctrlPressed) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACKSLASH -> if (shiftPressed) {
                    jumpToMatchingBracket()
                    return true
                }
                KeyEvent.KEYCODE_S -> {
                    keyCommandListener?.invoke(
                        if (shiftPressed) EditorKeyCommand.SAVE_AS else EditorKeyCommand.SAVE
                    )
                    return true
                }

                KeyEvent.KEYCODE_W -> {
                    keyCommandListener?.invoke(EditorKeyCommand.CLOSE)
                    return true
                }

                KeyEvent.KEYCODE_F -> {
                    keyCommandListener?.invoke(EditorKeyCommand.FIND)
                    return true
                }

                KeyEvent.KEYCODE_SLASH,
                KeyEvent.KEYCODE_NUMPAD_DIVIDE -> {
                    if (!readOnly) {
                        val syntax = CommentSyntaxRegistry.forLanguage(currentLanguage)
                        val changed = when {
                            syntax == null -> false
                            !document.hasSelection() && syntax.preferredLinePrefix != null ->
                                document.toggleLineComment(syntax.preferredLinePrefix.orEmpty())
                            syntax.hasBlockComment -> document.toggleBlockComment(
                                syntax.blockStart.orEmpty(),
                                syntax.blockEnd.orEmpty()
                            )
                            else -> commentPrefixForLanguage()?.let(document::toggleLineComment) == true
                        }
                        if (changed) {
                            onDocumentMutated()
                        }
                    }
                    return true
                }

                KeyEvent.KEYCODE_A -> {
                    document.selectAll()
                    showSelectionMenu()
                    notifySelectionChanged()
                    requestRender()
                    return true
                }

                KeyEvent.KEYCODE_C -> {
                    copySelectionToClipboard()
                    return true
                }

                KeyEvent.KEYCODE_X -> {
                    cutSelectionToClipboard()
                    return true
                }

                KeyEvent.KEYCODE_V -> {
                    pasteFromClipboard()
                    return true
                }

                KeyEvent.KEYCODE_Z -> {
                    undo()
                    return true
                }

                KeyEvent.KEYCODE_Y -> {
                    redo()
                    return true
                }
            }
        }

        if (!readOnly) {
            val unicodeChar = event.unicodeChar
            if (unicodeChar != 0 && !Character.isISOControl(unicodeChar)) {
                insertTypedText(unicodeChar.toChar().toString())
                return true
            }
        }

        return false
    }

    private fun commentPrefixForLanguage(): String? {
        return CommentSyntaxRegistry.forLanguage(currentLanguage)?.preferredLinePrefix
    }

    private fun moveCursorHorizontal(delta: Int, extendSelection: Boolean, byWord: Boolean = false) {
        val currentCaret =
            if (!extendSelection && document.hasSelection()) {
                if (delta < 0) {
                    min(document.selectionStart, document.selectionEnd)
                } else {
                    max(document.selectionStart, document.selectionEnd)
                }
            } else {
                document.selectionEnd
            }
        var target = currentCaret
        // 普通方向键先收拢选区，只有原本就是插入点时才跨过一个完整符号。
        if (extendSelection || !document.hasSelection()) repeat(abs(delta)) {
            target =
                if (delta < 0) {
                    if (byWord) document.previousWordOffset(target) else document.previousCursorOffset(target)
                } else {
                    if (byWord) document.nextWordOffset(target) else document.nextCursorOffset(target)
                }
        }
        if (extendSelection) {
            document.setSelection(document.selectionStart, target)
        } else {
            document.collapseSelection(target)
        }
        preferredColumnCells = null
        ensureCursorVisible()
        notifySelectionChanged()
        updateCompletion()
        requestRender()
    }

    private fun moveCursorVertical(deltaLines: Int, extendSelection: Boolean) {
        val caret = document.selectionEnd
        val layout = visualLayout()
        val currentLine = layout.rowForOffset(caret)
        val targetLine = (currentLine + deltaLines).coerceIn(0, layout.rows.lastIndex)
        val targetColumn = preferredColumnCells ?: layout.columnForOffset(caret)
        val targetOffset = layout.offsetForColumn(targetLine, targetColumn.toFloat())
        if (extendSelection) {
            document.setSelection(document.selectionStart, targetOffset)
        } else {
            document.collapseSelection(targetOffset)
        }
        preferredColumnCells = targetColumn
        ensureCursorVisible()
        notifySelectionChanged()
        updateCompletion()
        requestRender()
    }

    private fun pageRowCount(): Int = editorPageRowCount(
        height - verticalPaddingPx * 2f - viewportBottomPaddingPx, metrics.lineHeight)

    private fun scrollByKeyboard(rows: Int) {
        edgeBounce.cancel()
        scroller.forceFinished(true)
        removeCallbacks(flingRunnable)
        dismissSelectionMenu()
        hideCompletions()
        setScrollOffsets(scrollOffsetX, scrollOffsetY + rows * metrics.lineHeight, indicateScroll = true)
    }

    private fun moveCursorByPage(direction: Int, extendSelection: Boolean) {
        val layout = visualLayout()
        val row = layout.rowForOffset(document.selectionEnd)
        val targetColumn = preferredColumnCells ?: layout.columnForOffset(document.selectionEnd)
        val rows = pageRowCount()
        val nextRow = row + direction * rows
        val target = when {
            nextRow < 0 -> 0
            nextRow > layout.rows.lastIndex -> document.length()
            else -> layout.offsetForColumn(nextRow, targetColumn.toFloat())
        }
        val nextScroll = scrollOffsetY + direction * rows * metrics.lineHeight
        if (extendSelection) document.setSelection(document.selectionStart, target) else document.collapseSelection(target)
        preferredColumnCells = targetColumn
        edgeBounce.cancel()
        scroller.forceFinished(true)
        removeCallbacks(flingRunnable)
        dismissSelectionMenu()
        setScrollOffsets(scrollOffsetX, nextScroll, request = false, indicateScroll = true)
        ensureCursorVisible()
        notifySelectionChanged()
        updateCompletion()
        requestRender()
    }

    private fun applyScale(scaleFactor: Float, focusX: Float, focusY: Float) {
        if (!options.pinchZoom) return
        val oldScale = currentScale
        val newScale = (currentScale * scaleFactor).coerceIn(8f / options.fontSize, 40f / options.fontSize)
        if (abs(newScale - oldScale) < 0.001f) {
            return
        }

        if (wordWrap) {
            val anchor = screenToOffset(focusX, focusY)
            currentScale = newScale
            refreshPaints()
            val point = offsetToPoint(anchor)
            setScrollOffsets(0f, scrollOffsetY + point.y - metrics.lineHeight - focusY)
            return
        }
        val oldCharWidth = metrics.charWidth
        val oldLineHeight = metrics.lineHeight
        val oldTextLeft = textRegionLeft()
        val logicalX =
            if (oldCharWidth > 0f) {
                (scrollOffsetX + (focusX - oldTextLeft).coerceAtLeast(0f)) / oldCharWidth
            } else {
                0f
            }
        val logicalY =
            if (oldLineHeight > 0f) {
                (scrollOffsetY + (focusY - verticalPaddingPx).coerceAtLeast(0f)) / oldLineHeight
            } else {
                0f
            }

        currentScale = newScale
        refreshPaints()

        val newScrollX = logicalX * metrics.charWidth - (focusX - textRegionLeft())
        val newScrollY = logicalY * metrics.lineHeight - (focusY - verticalPaddingPx)
        setScrollOffsets(newScrollX, newScrollY)
    }

    private fun applyScroll(distanceX: Float, distanceY: Float) {
        if (!scroller.isFinished) {
            scroller.forceFinished(true)
        }
        val remainingY = edgeBounce.consumeReverseScroll(distanceY)
        val requestedY = scrollOffsetY + remainingY
        val clampedY = requestedY.coerceIn(0f, maxScrollY())
        edgeBounce.pull(requestedY - clampedY)
        setScrollOffsets(scrollOffsetX + distanceX, clampedY, indicateScroll = true)
    }

    private fun startFling(velocityX: Float, velocityY: Float) {
        if (edgeBounce.displacementPx != 0f) return
        if (hypot(velocityX.toDouble(), velocityY.toDouble()) < minFlingVelocity) {
            return
        }
        scroller.fling(
            scrollOffsetX.roundToInt(),
            scrollOffsetY.roundToInt(),
            (-velocityX).coerceIn(-maxFlingVelocity, maxFlingVelocity).roundToInt(),
            (-velocityY).coerceIn(-maxFlingVelocity, maxFlingVelocity).roundToInt(),
            0,
            maxScrollX().roundToInt(),
            0,
            maxScrollY().roundToInt()
        )
        // A MOVE that stopped the previous fling and the UP that starts this one can land in
        // the same frame, leaving the previous step still posted; drop it so only one runs.
        removeCallbacks(flingRunnable)
        postOnAnimation(flingRunnable)
    }

    private fun setScrollOffsets(x: Float, y: Float, request: Boolean = true, indicateScroll: Boolean = false) {
        val clampedX = x.coerceIn(0f, maxScrollX())
        val clampedY = y.coerceIn(0f, maxScrollY())
        val movedVertically = abs(clampedY - scrollOffsetY) >= 0.5f
        if (abs(clampedX - scrollOffsetX) < 0.5f && !movedVertically) {
            if (request) {
                requestRender()
            }
            return
        }
        scrollOffsetX = clampedX
        scrollOffsetY = clampedY
        if (indicateScroll && movedVertically) showScrollIndicator()
        updateSelectionMenu()
        notifyDiagnostic()
        if (request) {
            requestRender()
        }
    }

    private fun clampScrollOffsets() {
        setScrollOffsets(scrollOffsetX, scrollOffsetY)
    }

    private fun requestRender() {
        visualLayout()
        isDirty = true
        synchronized(renderSignal) {
            renderSignal.notifyAll()
        }
    }

    private fun startRenderThread() {
        if (renderThread?.isAlive == true) {
            requestRender()
            return
        }
        renderThread = RenderThread().also {
            it.start()
        }
        updateCaretBlink()
        requestRender()
    }

    private fun stopRenderThread() {
        caretBlink.update(false)
        val activeThread = renderThread ?: return
        renderThread = null
        activeThread.finish()
        synchronized(renderSignal) {
            renderSignal.notifyAll()
        }
        runCatching {
            activeThread.join(500)
        }
    }

    private fun onDocumentMutated() {
        if (isReleased) {
            return
        }
        clearFolding()
        edgeBounce.cancel()
        dismissSelectionMenu()
        diagnostics = emptyList()
        diagnosticDrawing = null
        diagnosticSnapshot = null
        preferredColumnCells = null
        ensureCursorVisible()
        notifySelectionChanged()
        requestHighlight()
        requestRender()
        updateCompletion()
        textChangedListener?.invoke(document.snapshot())
    }

    private fun requestHighlight(force: Boolean = false) {
        if (isReleased) {
            return
        }
        highlighter.requestHighlight(document.snapshot(), force)
    }

    private fun updateCaretBlink(restart: Boolean = false) {
        val snapshot = document.snapshot()
        val anchor = CaretAnchor(snapshot.owner, snapshot.version, document.selectionStart, document.selectionEnd)
        val changed = caretAnchor != anchor
        caretAnchor = anchor
        caretBlink.update(hostActive && !isReleased && isAttachedToWindow && isShown && holder.surface.isValid &&
            hasFocus() && hasWindowFocus() && !readOnly && !document.hasSelection(), restart || changed)
    }

    private fun publishEditorStatus() {
        val fold = currentFoldRegion()
        foldControlRegions = (collapsedRegions + listOfNotNull(fold)).distinct()
        boundSession?.let { session ->
            session.searchScope = document.searchScope
            val status = EditorStatus(document.canUndo(), document.canRedo(), document.selectionStart,
                document.selectionEnd, document.lineCount(), document.length(), document.version,
                hasComposingText(), bracketSnapshot?.match?.partner, fold != null, collapsedRegions.size)
            if (session.status != status) session.status = status
        }
    }

    private fun notifySelectionChanged() {
        revealFoldedRange(document.selectionStart, document.selectionEnd)
        if (!document.hasComposingRegion() && bracketHighlight === highlightSnapshot && ownsSnapshot(highlightSnapshot.text)) {
            updateFoldRegions(highlightSnapshot)
        }
        updateBracketMatching()
        publishEditorStatus()
        updateCaretBlink()
        notifyDiagnostic()
        updateSelectionMenu()
        val selection = ImeSelection(document.selectionStart, document.selectionEnd, document.composingStart, document.composingEnd)
        if (lastImeSelection != selection) {
            // 先记录再回调，输入法同步回传相同选区时不会重新触发通知。
            lastImeSelection = selection
            inputMethodManager?.updateSelection(this, selection.start, selection.end, selection.composingStart, selection.composingEnd)
        }
    }

    private fun clearBracketMatching() {
        bracketJob?.cancel()
        bracketJob = null
        bracketRequest = null
        bracketSnapshot = null
        boundSession?.let { it.status = it.status.copy(matchingBracket = null) }
    }

    private fun updateBracketMatching() {
        if (isReleased) return
        val text = document.snapshot()
        val highlight = bracketHighlight
        // 等待本修订的词法结果，避免短暂把字符串内的括号当成结构匹配。
        if (highlight == null || highlight !== highlightSnapshot || document.hasSelection() || hasComposingText() ||
            highlight.version != text.version || highlight.text.owner !== text.owner) {
            clearBracketMatching()
            return
        }
        // 同一文档修订和规则得出相同的词法范围，重新发布高亮时保留已完成或正在计算的配对。
        val request = BracketRequest(text.owner, text.version, document.selectionEnd, highlight.rules)
        if (request == bracketRequest) return
        clearBracketMatching()
        bracketRequest = request
        fun ignored(offset: Int): Boolean = when (highlight.kindAt(offset)) {
            EditorTokenKind.STRING, EditorTokenKind.COMMENT -> true
            else -> false
        }
        if (editorBracketAnchor(text, request.cursor, ::ignored) == null) { requestRender(); return }
        bracketJob = assistanceScope.launch {
            try {
                val match = withContext(Dispatchers.Default) {
                    val computation = currentCoroutineContext()
                    findEditorBracketMatch(text, request.cursor, ::ignored) { computation.ensureActive() }
                }
                if (bracketRequest !== request || !ownsSnapshot(text) || document.selectionEnd != request.cursor ||
                    document.hasSelection() || hasComposingText() || highlightSnapshot.rules !== request.rules) return@launch
                bracketSnapshot = match?.let { BracketSnapshot(request, it) }
                boundSession?.let { it.status = it.status.copy(matchingBracket = match?.partner) }
                requestRender()
            } catch (cancel: CancellationException) { throw cancel } catch (failure: Exception) {
                AppLogger.e("WorkspaceEditor", "括号匹配计算失败", failure)
                if (bracketRequest === request) {
                    clearBracketMatching()
                    requestRender()
                }
            }
        }
        requestRender()
    }

    fun jumpToMatchingBracket(): Boolean {
        val snapshot = bracketSnapshot ?: return false
        val request = snapshot.request
        if (isReleased || request.owner !== document.snapshot().owner || request.version != document.version ||
            request.rules !== bracketHighlight?.rules || request.cursor != document.selectionEnd ||
            document.hasSelection() || hasComposingText()) return false
        val target = snapshot.match.partner ?: return false
        hideCompletions()
        dismissSelectionMenu()
        document.collapseSelection(target)
        preferredColumnCells = null
        ensureCursorVisible()
        notifySelectionChanged()
        requestRender()
        return true
    }

    private fun clearFolding() {
        foldScanJob?.cancel()
        foldScanJob = null
        foldScanRequest = null
        foldRegions = emptyList()
        collapsedRegions = emptyList()
        foldControlRegions = emptyList()
        foldDrawing = null
        boundSession?.let { it.status = it.status.copy(canToggleFold = false, collapsedFoldCount = 0) }
    }

    private fun updateFoldRegions(highlight: HighlightSnapshot) {
        if (isReleased || document.hasComposingRegion() || foldScanRequest === highlight) return
        foldScanJob?.cancel()
        foldScanRequest = highlight
        foldScanJob = assistanceScope.launch {
            try {
                delay(80L)
                val regions = withContext(Dispatchers.Default) {
                    val computation = currentCoroutineContext()
                    scanEditorFoldRegions(highlight.text, ignored = { offset ->
                        val kind = highlight.kindAt(offset)
                        kind == EditorTokenKind.STRING || kind == EditorTokenKind.COMMENT
                    }, checkCancelled = { computation.ensureActive() })
                }
                if (!ownsSnapshot(highlight.text) || foldScanRequest !== highlight || bracketHighlight !== highlight) return@launch
                foldRegions = regions
                collapsedRegions = collapsedRegions.filter { it in regions }
                publishEditorStatus()
                requestRender()
            } catch (cancel: CancellationException) { throw cancel } catch (failure: Exception) {
                AppLogger.e("WorkspaceEditor", "计算折叠范围失败", failure)
                clearFolding()
                publishEditorStatus()
                requestRender()
            }
        }
    }

    private fun revealFoldedRange(start: Int, end: Int = start) {
        if (collapsedRegions.isEmpty()) return
        val reveal = editorFoldsToReveal(collapsedRegions, start, end)
        if (reveal.isNotEmpty()) collapsedRegions = collapsedRegions.filter { it !in reveal }
    }

    private fun currentFoldRegion(): EditorFoldRegion? {
        if (document.hasSelection() || hasComposingText()) return null
        val cursor = document.selectionEnd
        return foldRegions.filter { cursor >= document.getLineStart(it.startLine) && cursor <= it.closeOffset }
            .minByOrNull { it.closeOffset - it.openOffset }
    }

    fun toggleCurrentFold(): Boolean = if (isReleased) false else currentFoldRegion()?.let { toggleFold(it); true } ?: false

    fun expandAllFolds() {
        if (isReleased || collapsedRegions.isEmpty()) return
        collapsedRegions = emptyList()
        edgeBounce.cancel()
        clampScrollOffsets()
        notifySelectionChanged()
        requestRender()
    }

    private fun toggleFold(region: EditorFoldRegion) {
        if (hasComposingText()) return
        hideCompletions()
        dismissSelectionMenu()
        edgeBounce.cancel()
        if (region in collapsedRegions) collapsedRegions = collapsedRegions - region else {
            // 收起时把隐藏区内的选区明确移到开括号，不保留看不见的编辑光标。
            if (editorFoldsToReveal(listOf(region), document.selectionStart, document.selectionEnd).isNotEmpty()) {
                document.collapseSelection(region.openOffset)
            }
            collapsedRegions = collapsedRegions + region
        }
        scroller.forceFinished(true)
        clampScrollOffsets()
        notifySelectionChanged()
        requestRender()
    }

    private fun tryToggleFoldAt(x: Float, y: Float): Boolean {
        // 点击复用可见侧栏，行号横向滚动后不抢占已经露出的正文。
        if (x < 0f || x >= textClipLeft() || hasComposingText()) return false
        val layout = visualLayout()
        val controls = foldDrawing?.takeIf { it.layout === layout }?.controlsByRow ?: return false
        val centers = controls.entries.map { (row, region) ->
            val center = verticalPaddingPx + (row + .5f) * metrics.lineHeight - scrollOffsetY + edgeBounce.displacementPx
            center to region
        }.sortedBy { it.first }
        // 相邻触区在两中心的中点分界，孤立箭头可扩大到 44dp，避免小行高下触区重叠。
        val radius = max(metrics.lineHeight / 2f, density * 22f)
        for ((index, entry) in centers.withIndex()) {
            val (center, region) = entry
            val top = max(center - radius, centers.getOrNull(index - 1)?.let { (it.first + center) / 2f } ?: Float.NEGATIVE_INFINITY)
            val bottom = min(center + radius, centers.getOrNull(index + 1)?.let { (it.first + center) / 2f } ?: Float.POSITIVE_INFINITY)
            if (y >= top && y < bottom) { toggleFold(region); return true }
        }
        return false
    }

    private fun drawFoldControl(canvas: Canvas, region: EditorFoldRegion?, collapsed: Boolean, top: Float) {
        if (region == null) return
        foldPaint.color = theme.lineNumberColor.toArgb()
        foldPaint.textSize = min(metrics.lineHeight * .65f, foldIndicatorWidthPx)
        foldPaint.typeface = Typeface.DEFAULT
        foldPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(if (collapsed) "▸" else "▾", foldIndicatorWidthPx / 2f, top + metrics.baseline, foldPaint)
    }

    private fun drawFoldPlaceholder(canvas: Canvas, layout: EditorVisualLayout, line: Int, top: Float, textLeft: Float) {
        val row = layout.rows[line]
        if (foldDrawing?.takeIf { it.layout === layout }?.placeholdersByRow?.containsKey(line) != true) return
        foldPaint.color = theme.lineNumberColor.toArgb()
        foldPaint.textSize = textPaint.textSize
        foldPaint.textAlign = Paint.Align.LEFT
        val label = " …"
        val naturalX = textLeft + layout.columnForOffset(row.end, line) * metrics.charWidth - scrollOffsetX
        val right = canvas.width - horizontalPaddingPx
        val x = min(naturalX, right - foldPaint.measureText(label)).coerceAtLeast(textClipLeft())
        // 行尾已占满视口时给占位符留出可见底色，不绘制伪造的源代码字符。
        if (x < naturalX) canvas.drawRect(x, top, right, top + metrics.lineHeight, backgroundPaint)
        canvas.drawText(label, x, top + metrics.baseline, foldPaint)
    }

    private fun drawDiagnosticOverview(canvas: Canvas, layout: EditorVisualLayout) {
        val source = layout.text as? EditorTextSnapshot ?: return
        val drawing = diagnosticDrawing ?: return
        if (drawing.source.owner !== source.owner || drawing.source.version != source.version ||
            drawing.language != currentLanguage || drawing.language.lowercase() !in setOf("javascript", "js", "jsx")) return
        drawing.markers.forEach { marker ->
            canvas.drawRoundRect(marker.left, marker.top, marker.right, marker.bottom, density, density, overviewPaint)
        }
    }

    private fun updateCompletion(force: Boolean = false) {
        if (!hostActive || !completionEnabled || readOnly || document.hasSelection() || hasComposingText() || !hasFocus() || !hasWindowFocus()) {
            hideCompletions()
            return
        }
        val snapshot = document.snapshot()
        val cursor = document.selectionEnd
        val request = Triple(snapshot.owner, snapshot.version, cursor)
        if (completionRequest == request && !force) return
        hideCompletions()
        completionRequest = request
        val provider = completionProvider
        completionJob = assistanceScope.launch {
            try {
                delay(if (force) 0L else 100L)
                val result = withContext(Dispatchers.Default) {
                    if (force || provider.shouldShowCompletion(snapshot, cursor)) {
                        provider.getCompletionItems(snapshot, cursor) to provider.getPrefix(snapshot, cursor)
                    } else emptyList<CompletionItem>() to ""
                }
                if (!ownsSnapshot(snapshot) || completionRequest != request || provider !== completionProvider ||
                    !hostActive || !completionEnabled || readOnly || !hasFocus() || !hasWindowFocus() || document.hasSelection() ||
                    document.selectionEnd != cursor || hasComposingText()) return@launch
                completionItems = result.first
                completionPrefix = result.second
                selectedCompletion = 0
                if (completionItems.isNotEmpty()) {
                    completionCallback?.showCompletions(completionItems, completionPrefix)
                    completionCallback?.selectCompletion(0)
                }
            } catch (cancel: CancellationException) { throw cancel } catch (failure: Exception) {
                AppLogger.e("WorkspaceEditor", "计算补全失败", failure)
                hideCompletions()
            }
        }
    }

    private fun hideCompletions() {
        completionJob?.cancel()
        completionJob = null
        completionItems = emptyList()
        completionPrefix = ""
        completionCallback?.hideCompletions()
    }

    private fun refreshPaints() {
        val textSizePx =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                theme.fontSize.value.takeIf { it > 0f } ?: DEFAULT_TEXT_SIZE_SP,
                resources.displayMetrics
            ) * currentScale

        textPaint.typeface = editorTypeface
        metrics.update(textSizePx, options.lineSpacing)

        val textColor = theme.textColor.toArgb()
        val lineNumberColor = theme.lineNumberColor.toArgb()
        val backgroundColor = theme.background.toArgb()
        val gutterBackgroundColor = theme.gutterBackground.toArgb()
        val gutterBorderColor = theme.gutterBorder.toArgb()
        val selectionColor = theme.selectionColor.toArgb()
        val cursorColor = theme.cursorColor.toArgb()
        bracketFillPaint.color = theme.cursorColor.copy(alpha = 0.22f).toArgb()
        bracketBorderPaint.color = theme.cursorColor.copy(alpha = 0.85f).toArgb()


        lineNumberPaint.apply {
            textSize = textSizePx * 0.82f
            color = lineNumberColor
            typeface = editorTypeface
        }
        activeLineNumberPaint.apply {
            textSize = textSizePx * 0.82f
            color = textColor
            typeface = Typeface.create(editorTypeface, Typeface.BOLD)
        }

        textPaint.apply {
            color = textColor
            typeface = editorTypeface
        }
        systemGlyphPaint.apply {
            textSize = textSizePx
            color = textColor
            typeface = Typeface.DEFAULT
        }

        backgroundPaint.color = backgroundColor
        gutterPaint.color = gutterBackgroundColor
        gutterBorderPaint.color = gutterBorderColor
        indentGuidePaint.color = blendColors(backgroundColor, gutterBorderColor, 0.68f)
        activeGutterLinePaint.color = blendColors(gutterBackgroundColor, textColor, 0.08f)
        gutterAccentPaint.color = blendColors(gutterBackgroundColor, gutterBorderColor, 0.82f)
        selectionPaint.color = selectionColor
        cursorPaint.color = cursorColor
        currentLinePaint.color = blendColors(backgroundColor, selectionColor, 0.16f)
        scrollIndicatorPaint.color = blendColors(backgroundColor, textColor, 0.42f)
        composingPaint.color = cursorColor
        handlePaint.color = cursorColor
        handleStrokePaint.color = backgroundColor

        highlightRendering = EditorHighlightRendering(theme)
        editorStyleTypefaces = Array(4) { Typeface.create(editorTypeface, it) }
        systemStyleTypefaces = Array(4) { Typeface.create(Typeface.DEFAULT, it) }
        cachedGutterDigits = -1
        cachedGutterTextSize = -1f
        cachedGutterWidth = 0f
    }

    private fun blendColors(baseColor: Int, overlayColor: Int, overlayRatio: Float): Int {
        val ratio = overlayRatio.coerceIn(0f, 1f)
        val red =
            (Color.red(baseColor) + (Color.red(overlayColor) - Color.red(baseColor)) * ratio)
                .roundToInt()
                .coerceIn(0, 255)
        val green =
            (Color.green(baseColor) + (Color.green(overlayColor) - Color.green(baseColor)) * ratio)
                .roundToInt()
                .coerceIn(0, 255)
        val blue =
            (Color.blue(baseColor) + (Color.blue(overlayColor) - Color.blue(baseColor)) * ratio)
                .roundToInt()
                .coerceIn(0, 255)
        return Color.argb(255, red, green, blue)
    }

    private fun drawEditor(canvas: Canvas) {
        canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), backgroundPaint)

        val layout = visualSnapshot
        val lineCount = layout.rows.size
        if (lineCount <= 0) {
            return
        }

        val gutterWidth = gutterWidth()
        val textRegionLeft = gutterWidth
        if (gutterWidth > 0f) {
            canvas.drawRect(0f, 0f, textClipLeft(), canvas.height.toFloat(), gutterPaint)
        }

        val drawing = foldDrawing?.takeIf { it.layout === layout }
        val bounce = edgeBounce.displacementPx
        canvas.save()
        canvas.translate(0f, bounce)
        val effectiveScrollY = scrollOffsetY - bounce
        val firstVisibleLine =
            max(
                0,
                ((effectiveScrollY - verticalPaddingPx) / metrics.lineHeight).toInt()
            )
        val lastVisibleLine =
            min(
                lineCount - 1,
                ceil(
                    ((effectiveScrollY + canvas.height - verticalPaddingPx) / metrics.lineHeight)
                        .toDouble()
                ).toInt()
            )

        val cursorLine = layout.rowForOffset(document.selectionEnd)
        if (!document.hasSelection() && cursorLine in firstVisibleLine..lastVisibleLine) {
            val lineTop = verticalPaddingPx + cursorLine * metrics.lineHeight - scrollOffsetY
            if (showLineNumbers && gutterWidth > 0f) {
                canvas.drawRect(
                    0f,
                    lineTop,
                    gutterWidth,
                    lineTop + metrics.lineHeight,
                    activeGutterLinePaint
                )
            }
            canvas.drawRect(
                textRegionLeft,
                lineTop,
                canvas.width.toFloat(),
                lineTop + metrics.lineHeight,
                currentLinePaint
            )
        }

        for (line in firstVisibleLine..lastVisibleLine) {
            val lineTop = verticalPaddingPx + line * metrics.lineHeight - scrollOffsetY
            if (showLineNumbers) {
                drawLineNumber(canvas, layout, line, lineTop, cursorLine, gutterWidth)
            }
        }
        // 仅固定箭头绘制区，行号随横向滚动时也不会覆盖箭头。
        canvas.drawRect(0f, -bounce, foldIndicatorWidthPx, canvas.height - bounce, gutterPaint)
        for ((row, region) in drawing?.controlsByRow.orEmpty()) {
            if (row in firstVisibleLine..lastVisibleLine) {
                val top = verticalPaddingPx + row * metrics.lineHeight - scrollOffsetY
                drawFoldControl(canvas, region, region in layout.collapsedRegions, top)
            }
        }

        val drawnText = layout.text as? EditorTextSnapshot
        val currentHighlight = highlightSnapshot
        val highlight = currentHighlight.takeIf { options.syntaxHighlight }
        val brackets = bracketSnapshot?.takeIf {
            drawnText != null && it.request.owner === drawnText.owner && it.request.version == drawnText.version &&
                it.request.rules === currentHighlight.rules && it.request.cursor == document.selectionEnd &&
                !document.hasSelection() && !hasComposingText()
        }?.match
        val rendering = highlightRendering
        canvas.save()
        canvas.clipRect(textClipLeft(), 0f, canvas.width.toFloat(), canvas.height.toFloat())
        for (line in firstVisibleLine..lastVisibleLine) {
            val lineTop = verticalPaddingPx + line * metrics.lineHeight - scrollOffsetY
            drawIndentGuides(canvas, layout, line, lineTop, textRegionLeft)
            drawSearchForLine(canvas, layout, line, lineTop, textRegionLeft)
            drawBracketMatch(canvas, layout, line, lineTop, textRegionLeft, brackets)
            drawTextForLine(canvas, layout, line, lineTop, textRegionLeft, highlight, rendering)
            drawFoldPlaceholder(canvas, layout, line, lineTop, textRegionLeft)
            drawWhitespace(canvas, layout, line, lineTop, textRegionLeft)
            drawSelectionForLine(canvas, layout, line, lineTop, textRegionLeft)
            drawDiagnosticUnderline(canvas, layout, line, lineTop, textRegionLeft)
            drawComposingUnderline(canvas, layout, line, lineTop, textRegionLeft)
            drawCursorForLine(canvas, layout, line, lineTop, cursorLine, textRegionLeft)
        }
        canvas.restore()

        canvas.restore()
        if (document.hasSelection()) {
            drawSelectionHandles(canvas, layout)
        }
        drawVerticalScrollIndicator(canvas, lineCount)
        drawDiagnosticOverview(canvas, layout)
    }

    private fun drawBracketMatch(canvas: Canvas, layout: EditorVisualLayout, line: Int, top: Float, textLeft: Float, match: EditorBracketMatch?) {
        if (match == null) return
        val row = layout.rows[line]
        fun drawBracket(offset: Int) {
            if (offset !in row.start until row.end) return
            val left = textLeft + layout.columnForOffset(offset, line) * metrics.charWidth - scrollOffsetX
            val right = textLeft + layout.columnForOffset(offset + 1, line) * metrics.charWidth - scrollOffsetX
            val bottom = top + metrics.lineHeight
            canvas.drawRoundRect(left, top, right, bottom, density * 2f, density * 2f,
                if (match.partner == null) unmatchedBracketPaint else bracketFillPaint)
            if (match.partner != null) canvas.drawRoundRect(left, top, right, bottom, density * 2f, density * 2f, bracketBorderPaint)
        }
        drawBracket(match.anchor)
        match.partner?.let(::drawBracket)
    }

    private fun drawDiagnosticUnderline(canvas: Canvas, layout: EditorVisualLayout, line: Int, top: Float, textLeft: Float) {
        val row = layout.rows[line]
        val source = layout.text as? EditorTextSnapshot ?: return
        val drawing = diagnosticDrawing ?: return
        if (drawing.source.owner !== source.owner || drawing.source.version != source.version || drawing.language != currentLanguage) return
        for (diagnostic in drawing.items) {
            val range = diagnosticRowRange(diagnostic, row, layout.text) ?: continue
            if (diagnostic.start == diagnostic.end && layout.rowForOffset(diagnostic.start) != line) continue
            val left = textLeft + layout.columnForOffset(range.first, line) * metrics.charWidth - scrollOffsetX
            val end = textLeft + layout.columnForOffset(range.last, line) * metrics.charWidth - scrollOffsetX
            val right = max(left + metrics.charWidth * 0.6f, end)
            val y = top + metrics.baseline + density * 3f
            val step = density * 2f
            var x = left.coerceAtLeast(textClipLeft() - step)
            var up = true
            while (x < min(right, width.toFloat())) {
                val next = min(x + step, right)
                canvas.drawLine(x, y + if (up) -density else density, next, y + if (up) density else -density, diagnosticPaint)
                x = next
                up = !up
            }
        }
    }

    private fun drawVerticalScrollIndicator(canvas: Canvas, visualLineCount: Int) {
        val alpha = scrollIndicator.alphaAt(SystemClock.uptimeMillis())
        if (alpha <= 0f) return
        val content = verticalPaddingPx * 2f + visualLineCount * metrics.lineHeight
        val thumb = editorScrollThumb(canvas.height.toFloat(), content, scrollOffsetY, density) ?: return
        val right = canvas.width - density * 4f
        val width = density * 3f
        val radius = width / 2f
        scrollIndicatorPaint.alpha = (255f * alpha).roundToInt()
        canvas.drawRoundRect(right - width, thumb.top, right, thumb.top + thumb.height, radius, radius, scrollIndicatorPaint)
    }

    private fun drawLineNumber(
        canvas: Canvas,
        layout: EditorVisualLayout,
        line: Int,
        lineTop: Float,
        currentLine: Int,
        gutterWidth: Float
    ) {
        val baseline = lineTop + metrics.baseline
        if (baseline < 0f || baseline > canvas.height + metrics.lineHeight) {
            return
        }
        if (!layout.rows[line].first) {
            if (options.wrapMarkers) canvas.drawText("↳", gutterWidth - gutterTrailingPaddingPx() - if (options.fixedLineNumbers) 0f else scrollOffsetX, baseline, lineNumberPaint)
            return
        }
        val label = (layout.rows[line].logicalLine + 1).toString()
        val x = gutterWidth - gutterTrailingPaddingPx() - if (options.fixedLineNumbers) 0f else scrollOffsetX
        if (layout.rows[line].logicalLine == layout.rows[currentLine].logicalLine) {
            canvas.drawText(label, x, baseline, activeLineNumberPaint)
            return
        }
        canvas.drawText(label, x, baseline, lineNumberPaint)
    }

    private fun drawIndentGuides(canvas: Canvas, layout: EditorVisualLayout, line: Int, lineTop: Float, textRegionLeft: Float) {
        if (!options.indentGuides || !layout.rows[line].first) return
        val lineStart = layout.rows[line].start
        val lineEnd = layout.rows[line].end
        val text = layout.text
        var cells = 0
        var indentLevels = 0
        for (offset in lineStart until lineEnd) {
            val char = text[offset]
            if (char == ' ') {
                cells += 1
            } else if (char == '\t') {
                cells += options.indentWidth
            } else {
                indentLevels = cells / options.indentWidth
                break
            }
        }
        if (indentLevels == 0 && cells > 0) {
            indentLevels = cells / options.indentWidth
        }

        for (level in 1..indentLevels) {
            val x =
                textRegionLeft +
                    level * options.indentWidth * metrics.charWidth -
                    scrollOffsetX -
                    metrics.charWidth * 0.5f
            if (x < textClipLeft() || x > width.toFloat()) {
                continue
            }
            canvas.drawLine(
                x,
                lineTop + density * 2f,
                x,
                lineTop + metrics.lineHeight - density * 2f,
                indentGuidePaint
            )
        }
    }

    private fun drawSearchForLine(canvas: Canvas, layout: EditorVisualLayout, line: Int, top: Float, textLeft: Float) {
        val ranges = searchRanges
        if (ranges.isEmpty()) return
        val start = layout.rows[line].start
        val end = layout.rows[line].end
        val found = ranges.binarySearchBy(start) { it.first }
        var index = if (found >= 0) found else max(0, -found - 2)
        while (index < ranges.size && ranges[index].first <= end) {
            val match = ranges[index]
            val from = max(start, match.first)
            val to = min(end, match.last + 1)
            if (match.isEmpty() && layout.rowForOffset(match.first) == line) {
                searchPaint.color = (if (index == activeSearchMatch) theme.activeSearchMatchColor else theme.searchMatchColor).toArgb()
                val x = textLeft + layout.columnForOffset(match.first, line) * metrics.charWidth - scrollOffsetX
                canvas.drawRect(x, top, x + cursorWidthPx, top + metrics.lineHeight, searchPaint)
            }
            if (to > from) {
                searchPaint.color = (if (index == activeSearchMatch) theme.activeSearchMatchColor else theme.searchMatchColor).toArgb()
                canvas.drawRect(textLeft + (layout.columnForOffset(from, line) * metrics.charWidth) - scrollOffsetX, top,
                    textLeft + (layout.columnForOffset(to, line) * metrics.charWidth) - scrollOffsetX, top + metrics.lineHeight, searchPaint)
            }
            index++
        }
    }

    private fun drawSelectionForLine(
        canvas: Canvas,
        layout: EditorVisualLayout,
        line: Int,
        lineTop: Float,
        textRegionLeft: Float
    ) {
        if (!document.hasSelection()) {
            return
        }

        val selectionStart = min(document.selectionStart, document.selectionEnd)
        val selectionEnd = max(document.selectionStart, document.selectionEnd)
        val lineStart = layout.rows[line].start
        val lineEnd = layout.rows[line].end

        val start = max(selectionStart, lineStart)
        val end = min(selectionEnd, lineEnd)

        if (selectionEnd <= lineStart || selectionStart >= lineEnd) {
            return
        }

        if (start == end && !(selectionStart < lineStart && selectionEnd > lineStart)) {
            return
        }

        val left =
            if (selectionStart < lineStart) {
                textRegionLeft
            } else {
                textRegionLeft + (layout.columnForOffset(start, line) * metrics.charWidth) - scrollOffsetX
            }
        val right =
            if (selectionEnd > lineEnd) {
                textRegionLeft + (layout.columnForOffset(lineEnd, line) * metrics.charWidth) - scrollOffsetX
            } else {
                textRegionLeft + (layout.columnForOffset(end, line) * metrics.charWidth) - scrollOffsetX
            }
        if (right <= left) {
            return
        }

        canvas.drawRect(
            left.coerceAtLeast(textClipLeft()),
            lineTop,
            right.coerceAtMost(width.toFloat()),
            lineTop + metrics.lineHeight,
            selectionPaint
        )
    }

    private fun drawTextForLine(
        canvas: Canvas,
        layout: EditorVisualLayout,
        line: Int,
        lineTop: Float,
        textRegionLeft: Float,
        highlight: HighlightSnapshot?,
        rendering: EditorHighlightRendering,
    ) {
        val row = layout.rows[line]
        val lineStart = row.start
        val lineEnd = row.end
        val text = layout.text
        val drawnText = text as? EditorTextSnapshot
        val spans = drawnText?.let { highlight?.spansForDrawing(it, row.logicalLine) }.orEmpty()
        val logicalStart = if (drawnText != null && !row.first && spans.isNotEmpty()) {
            drawnText.lines.start(row.logicalLine)
        } else {
            lineStart
        }
        val localStart = lineStart - logicalStart
        // 软换行可能从逻辑行中间开始，跳过整个样式区间的前缀。
        var spanIndex = if (row.first) 0 else {
            val preceding = spans.binarySearch { if (it.end <= localStart) -1 else 1 }
            -preceding - 1
        }
        var currentStyle = EditorHighlightStyle.Default
        var resolvedStyle = rendering.resolve(currentStyle)
        var x = textRegionLeft - scrollOffsetX
        val baseline = lineTop + metrics.baseline
        val leftClip = textClipLeft() - metrics.charWidth * options.indentWidth
        val rightClip = width.toFloat() + metrics.charWidth * TAB_SPACES

        var offset = lineStart
        var runStart = -1
        var runEnd = -1
        var runX = 0f
        var runStyle = resolvedStyle

        fun flushRun() {
            if (runStart < 0 || runEnd <= runStart) {
                return
            }
            applyHighlightStyle(textPaint, runStyle, false)
            canvas.drawText(text, runStart, runEnd, runX, baseline, textPaint)
            runStart = -1
            runEnd = -1
        }

        while (offset < lineEnd) {
            val nextOffset = editorNextSymbolOffset(text, offset, lineEnd)
            val cellWidth = layout.cellWidth(offset, lineEnd)
            val advance = metrics.charWidth * cellWidth
            if (x + advance < leftClip) {
                x += advance
                offset = nextOffset
                continue
            }
            if (x > rightClip) {
                flushRun()
                break
            }

            if (text[offset] != '\t') {
                val usesSystemGlyphPaint =
                    if (nextOffset == offset + 1) {
                        shouldRenderWithSystemGlyphs(text[offset].code)
                    } else {
                        shouldRenderWithSystemGlyphs(text, offset, nextOffset)
                    }
                val localOffset = offset - logicalStart
                while (spanIndex < spans.size && spans[spanIndex].end <= localOffset) spanIndex++
                val span = spans.getOrNull(spanIndex)
                val style = if (span != null && span.start <= localOffset) span.style else EditorHighlightStyle.Default
                if (style != currentStyle) {
                    currentStyle = style
                    resolvedStyle = rendering.resolve(style)
                }
                val canBatch =
                    !usesSystemGlyphPaint &&
                        cellWidth == 1 &&
                        nextOffset == offset + 1

                if (canBatch) {
                    if (runStart >= 0 && runStyle == resolvedStyle && runEnd == offset) {
                        runEnd = nextOffset
                    } else {
                        flushRun()
                        runStart = offset
                        runEnd = nextOffset
                        runX = x
                        runStyle = resolvedStyle
                    }
                } else {
                    flushRun()
                    val paint = if (usesSystemGlyphPaint) systemGlyphPaint else textPaint
                    applyHighlightStyle(paint, resolvedStyle, usesSystemGlyphPaint)
                    canvas.drawText(text, offset, nextOffset, x, baseline, paint)
                }
            } else {
                flushRun()
            }
            x += advance
            offset = nextOffset
        }
        flushRun()
    }

    private fun drawWhitespace(canvas: Canvas, layout: EditorVisualLayout, rowIndex: Int, top: Float, left: Float) {
        if (!options.whitespace) return
        systemGlyphPaint.typeface = Typeface.DEFAULT
        systemGlyphPaint.isUnderlineText = false
        systemGlyphPaint.isStrikeThruText = false
        val row = layout.rows[rowIndex]
        var offset = row.start
        var x = left - scrollOffsetX
        while (offset < row.end) {
            val char = layout.text[offset]
            val advance = layout.cellWidth(offset, row.end) * metrics.charWidth
            val isolated = char == ' ' && (offset == 0 || layout.text[offset - 1] != ' ') &&
                (offset + 1 == layout.text.length || layout.text[offset + 1] != ' ')
            if (x + advance >= textClipLeft() && x <= width && (char == '\t' || (char == ' ' && (!options.hideSingleSpaces || !isolated)))) {
                systemGlyphPaint.color = theme.lineNumberColor.toArgb()
                canvas.drawText(if (char == '\t') "→" else "·", x, top + metrics.baseline, systemGlyphPaint)
            }
            x += advance
            offset = editorNextSymbolOffset(layout.text, offset, row.end)
        }
    }

    private fun drawComposingUnderline(
        canvas: Canvas,
        layout: EditorVisualLayout,
        line: Int,
        lineTop: Float,
        textRegionLeft: Float
    ) {
        if (!document.hasComposingRegion()) {
            return
        }
        val composingStart = document.composingStart
        val composingEnd = document.composingEnd
        val lineStart = layout.rows[line].start
        val lineEnd = layout.rows[line].end
        val start = max(composingStart, lineStart)
        val end = min(composingEnd, lineEnd)
        if (start >= end) {
            return
        }
        val left = textRegionLeft + (layout.columnForOffset(start, line) * metrics.charWidth) - scrollOffsetX
        val right = textRegionLeft + (layout.columnForOffset(end, line) * metrics.charWidth) - scrollOffsetX
        val y = lineTop + metrics.lineHeight - density * 3f
        canvas.drawLine(left, y, right, y, composingPaint)
    }

    private fun drawCursorForLine(
        canvas: Canvas,
        layout: EditorVisualLayout,
        line: Int,
        lineTop: Float,
        cursorLine: Int,
        textRegionLeft: Float
    ) {
        if (!caretBlink.visible || document.hasSelection() || line != cursorLine) {
            return
        }
        val x = textRegionLeft + (layout.columnForOffset(document.selectionEnd, line) * metrics.charWidth) - scrollOffsetX
        canvas.drawRect(
            x,
            lineTop + density,
            x + cursorWidthPx,
            lineTop + metrics.lineHeight - density,
            cursorPaint
        )
    }

    private fun drawSelectionHandles(canvas: Canvas, layout: EditorVisualLayout) {
        val handles = selectionHandleCenters(layout) ?: return
        drawHandle(canvas, handles.start)
        drawHandle(canvas, handles.end)
    }

    private fun drawHandle(canvas: Canvas, center: PointF) {
        canvas.drawLine(
            center.x,
            center.y - metrics.lineHeight * 0.45f,
            center.x,
            center.y,
            handlePaint
        )
        canvas.drawCircle(center.x, center.y, handleRadiusPx, handlePaint)
        canvas.drawCircle(center.x, center.y, handleRadiusPx, handleStrokePaint)
    }

    private fun applyHighlightStyle(paint: Paint, style: EditorResolvedHighlightStyle, systemGlyph: Boolean) {
        val typefaceStyle = (if (style.bold) Typeface.BOLD else Typeface.NORMAL) or
            (if (style.italic) Typeface.ITALIC else Typeface.NORMAL)
        paint.typeface = if (systemGlyph) systemStyleTypefaces[typefaceStyle] else editorStyleTypefaces[typefaceStyle]
        paint.color = style.color
        paint.isUnderlineText = style.underline
        paint.isStrikeThruText = style.strike
    }

    private fun contentHeightPx(): Float {
        return verticalPaddingPx * 2f + visualLayout().rows.size * metrics.lineHeight
    }

    private fun contentWidthPx(): Float {
        return horizontalPaddingPx + document.maxLineCells * metrics.charWidth + horizontalPaddingPx
    }

    private fun gutterWidth(): Float {
        if (!showLineNumbers) return minimumGutterWidthPx
        val digits = document.lineDigits()
        val textSize = lineNumberPaint.textSize
        if (digits != cachedGutterDigits || abs(textSize - cachedGutterTextSize) >= 0.5f) {
            val digitsText = "9".repeat(digits)
            val lineNumberWidth = lineNumberPaint.measureText(digitsText)
            val padding = max(gutterLeadingPaddingPx(), foldIndicatorWidthPx + density * 2f) + gutterTrailingPaddingPx()
            cachedGutterWidth = max(lineNumberWidth + padding, minimumGutterWidthPx)
            cachedGutterDigits = digits
            cachedGutterTextSize = textSize
        }
        return cachedGutterWidth
    }

    private fun textClipLeft(): Float = if (showLineNumbers) {
        if (options.fixedLineNumbers) gutterWidth() else (gutterWidth() - scrollOffsetX).coerceAtLeast(foldIndicatorWidthPx)
    } else minimumGutterWidthPx

    private fun textRegionLeft(): Float {
        return gutterWidth()
    }

    private fun gutterLeadingPaddingPx(): Float {
        return when (document.lineDigits()) {
            1 -> density * 5f
            2 -> density * 6f
            3 -> density * 7f
            else -> density * 8f
        }
    }

    private fun gutterTrailingPaddingPx(): Float {
        return when (document.lineDigits()) {
            1 -> density * 5f
            2 -> density * 6f
            3 -> density * 7f
            else -> density * 8f
        }
    }

    private fun textViewportWidth(): Float {
        return max(0f, width.toFloat() - textRegionLeft() - horizontalPaddingPx)
    }

    private fun maxScrollX(): Float {
        if (wordWrap) return 0f
        return max(0f, contentWidthPx() - textViewportWidth())
    }

    private fun maxScrollY(): Float {
        return max(0f, contentHeightPx() - height.toFloat())
    }

    private fun xForOffsetInLine(offset: Int): Float = visualLayout().columnForOffset(offset) * metrics.charWidth

    private fun screenToOffset(x: Float, y: Float): Int {
        val layout = visualLayout()
        val row = ((y - edgeBounce.displacementPx + scrollOffsetY - verticalPaddingPx) / metrics.lineHeight).toInt().coerceIn(0, layout.rows.lastIndex)
        val column = (scrollOffsetX + x - textRegionLeft()).coerceAtLeast(0f) / metrics.charWidth
        return layout.offsetForColumn(row, column)
    }

    private fun offsetToPoint(offset: Int, layout: EditorVisualLayout = visualLayout()): Point {
        val row = layout.rowForOffset(offset)
        val x = textRegionLeft() + layout.columnForOffset(offset, row) * metrics.charWidth - scrollOffsetX
        val y = verticalPaddingPx + row * metrics.lineHeight - scrollOffsetY + metrics.lineHeight + edgeBounce.displacementPx
        return Point(x.roundToInt(), y.roundToInt())
    }

    /** 面板和键盘动画不能抢走滚动位置，仅保持变化前已可见的编辑光标。 */
    private fun shouldFollowCursorOnViewportChange(viewportWidth: Int, viewportHeight: Int): Boolean {
        if (!hasFocus() || !scroller.isFinished || hasMovedBeyondTouchSlop || isScaling ||
            viewportWidth <= 0 || viewportHeight <= 0) return false
        // 尺寸回调时 View 已使用新宽高，旧快照仍能准确判断换行前的光标位置。
        val layout = visualSnapshot
        val point = offsetToPoint(document.selectionEnd, layout)
        val lineTop = verticalPaddingPx + layout.rowForOffset(document.selectionEnd) * metrics.lineHeight - scrollOffsetY
        val bottomLimit = viewportHeight - verticalPaddingPx - viewportBottomPaddingPx
        // 滚动偏移会忽略不足半像素的变化，边缘可见性使用相同容差。
        val tolerance = 0.5f
        return lineTop >= verticalPaddingPx - tolerance && lineTop + metrics.lineHeight <= bottomLimit + tolerance &&
            point.x >= textRegionLeft() - tolerance && point.x <= viewportWidth - horizontalPaddingPx + tolerance
    }

    private fun ensureCursorVisible() {
        edgeBounce.cancel()
        revealFoldedRange(document.selectionStart, document.selectionEnd)
        val line = visualLayout().rowForOffset(document.selectionEnd)
        val point = offsetToPoint(document.selectionEnd)
        val lineTop = verticalPaddingPx + line * metrics.lineHeight - scrollOffsetY
        val lineBottom = lineTop + metrics.lineHeight
        val leftLimit = textRegionLeft() + metrics.charWidth * 2f
        val rightLimit = width - horizontalPaddingPx - metrics.charWidth * 2f
        val topLimit = verticalPaddingPx
        val bottomLimit =
            max(
                topLimit + metrics.lineHeight,
                height - verticalPaddingPx - viewportBottomPaddingPx
            )

        var newScrollX = scrollOffsetX
        var newScrollY = scrollOffsetY

        if (point.x < leftLimit) {
            newScrollX -= (leftLimit - point.x)
        } else if (point.x > rightLimit) {
            newScrollX += (point.x - rightLimit)
        }

        if (lineTop < topLimit) {
            newScrollY -= (topLimit - lineTop)
        } else if (lineBottom > bottomLimit) {
            newScrollY += (lineBottom - bottomLimit)
        }

        setScrollOffsets(newScrollX, newScrollY, request = false)
    }

    private fun detectHandleHit(x: Float, y: Float): DragHandle {
        val centers = selectionHandleCenters() ?: return DragHandle.NONE
        val startDistance = hypot((x - centers.start.x).toDouble(), (y - centers.start.y).toDouble())
        val endDistance = hypot((x - centers.end.x).toDouble(), (y - centers.end.y).toDouble())
        val threshold = handleRadiusPx * 2.25f
        return when {
            startDistance <= threshold && endDistance <= threshold -> {
                if (startDistance <= endDistance) DragHandle.START else DragHandle.END
            }
            startDistance <= threshold -> DragHandle.START
            endDistance <= threshold -> DragHandle.END
            else -> DragHandle.NONE
        }
    }

    private fun updateSelectionFromHandle(handle: DragHandle, x: Float, y: Float) {
        if (!document.hasSelection()) {
            return
        }
        val otherStart = min(document.selectionStart, document.selectionEnd)
        val otherEnd = max(document.selectionStart, document.selectionEnd)
        val offset = screenToOffset(x, y)
        when (handle) {
            DragHandle.START -> document.setSelection(offset, otherEnd)
            DragHandle.END -> document.setSelection(otherStart, offset)
            DragHandle.NONE -> Unit
        }
        ensureCursorVisible()
    }

    private fun selectionHandleCenters(layout: EditorVisualLayout = visualLayout()): HandleCenters? {
        if (!document.hasSelection()) {
            return null
        }
        val start = min(document.selectionStart, document.selectionEnd)
        val end = max(document.selectionStart, document.selectionEnd)
        val startPoint = offsetToPoint(start, layout)
        val endPoint = offsetToPoint(end, layout)
        return HandleCenters(
            start = PointF(startPoint.x.toFloat(), startPoint.y.toFloat()),
            end = PointF(endPoint.x.toFloat(), endPoint.y.toFloat())
        )
    }

    internal fun setHostActive(active: Boolean) {
        if (hostActive == active || isReleased) return
        hostActive = active
        if (!active) {
            pressedModifierKeys.clear()
            completionEnterKeyCode = null
            dismissSelectionMenu()
            hideCompletions()
            diagnosticListener?.invoke(null)
            clearFocus()
        } else {
            completionRequest = null
            updateCompletion()
            notifyDiagnostic()
        }
        updateCaretBlink()
    }

    internal fun setSelectionMenuListener(listener: ((EditorSelectionMenuState?) -> Unit)?) {
        selectionMenuListener = listener
    }

    internal fun dismissSelectionMenu() {
        selectionMenuVisible = false
        selectionMenuListener?.invoke(null)
    }

    private fun showSelectionMenu() {
        if (!hostActive) return
        selectionMenuVisible = true
        updateSelectionMenu()
    }

    private fun updateSelectionMenu() {
        if (!hostActive || !selectionMenuVisible || width <= 0 || height <= 0) {
            selectionMenuListener?.invoke(null)
            return
        }
        val start = min(document.selectionStart, document.selectionEnd)
        val end = max(document.selectionStart, document.selectionEnd)
        val first = offsetToPoint(start)
        val last = offsetToPoint(end)
        val sameRow = visualLayout().rowForOffset(start) == visualLayout().rowForOffset(end)
        val left = if (sameRow) min(first.x, last.x) else textRegionLeft().roundToInt()
        val right = if (sameRow) max(first.x, last.x) else width
        val top = (first.y - metrics.lineHeight).roundToInt().coerceIn(0, height)
        val bottom = last.y.coerceIn(top, height)
        selectionMenuListener?.invoke(EditorSelectionMenuState(start, end,
            IntRect(left.coerceIn(0, width), top, right.coerceIn(0, width), bottom)))
    }

    internal fun performSelectionAction(action: EditorSelectionAction) {
        when (action) {
            EditorSelectionAction.SELECT_ALL -> {
                document.selectAll()
                notifySelectionChanged()
                showSelectionMenu()
                requestRender()
            }
            EditorSelectionAction.COPY -> {
                copySelectionToClipboard()
                dismissSelectionMenu()
            }
            EditorSelectionAction.CUT -> { cutSelectionToClipboard(); dismissSelectionMenu() }
            EditorSelectionAction.PASTE -> { pasteFromClipboard(); dismissSelectionMenu() }
            EditorSelectionAction.FIND, EditorSelectionAction.FIND_IN_SELECTION -> dismissSelectionMenu()
        }
    }

    private fun copySelectionToClipboard(showFeedback: Boolean = true): Boolean {
        if (!document.hasSelection()) return false
        val clipboard = clipboardManager ?: return false
        val start = min(document.selectionStart, document.selectionEnd)
        val end = max(document.selectionStart, document.selectionEnd)
        val selectedText = document.text().subSequence(start, end).toString()
        clipboard.setPrimaryClip(ClipData.newPlainText("Code", selectedText))
        if (showFeedback) OKToast.success(context, R.string.file_op_copy_success, OKToast.LENGTH_SHORT).show()
        return true
    }

    private fun cutSelectionToClipboard() {
        if (readOnly || !document.hasSelection()) {
            return
        }
        // 剪贴板写入成功后再删除选区，只提示最终的剪切操作。
        if (!copySelectionToClipboard(showFeedback = false)) return
        document.replaceSelection("", recordHistory = true)
        onDocumentMutated()
        OKToast.success(context, R.string.file_op_cut_success, OKToast.LENGTH_SHORT).show()
    }

    private fun pasteFromClipboard() {
        if (readOnly) {
            return
        }
        val clip = clipboardManager?.primaryClip ?: return
        if (clip.itemCount <= 0) {
            return
        }
        val pasted =
            clip.getItemAt(0).coerceToText(context)?.toString()?.replace("\r\n", "\n")?.replace('\r', '\n')
                ?: return
        if (pasted.isEmpty()) {
            return
        }
        pasteEditorText(pasted)
    }

    private fun showSoftKeyboard() {
        if (readOnly) {
            return
        }
        if (!hasFocus()) {
            requestFocus()
        }
        inputMethodManager?.restartInput(this)
        inputMethodManager?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideSoftKeyboard() {
        inputMethodManager?.hideSoftInputFromWindow(windowToken, 0)
    }

    private fun spToPx(valueSp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            valueSp,
            resources.displayMetrics
        )
    }

    private fun loadEditorTypeface(): Typeface {
        return try {
            resources.getFont(com.ai.assistance.operit.terminal.R.font.jetbrains_mono_nerd_font_regular)
        } catch (_: Exception) {
            Typeface.MONOSPACE
        }
    }

    private fun shouldRenderWithSystemGlyphs(codePoint: Int): Boolean {
        return codePoint in 0x1F000..0x1FAFF ||
            codePoint in 0x2600..0x27BF ||
            codePoint in 0x1F3FB..0x1F3FF ||
            codePoint in 0x1F1E6..0x1F1FF ||
            codePoint in 0xFE00..0xFE0F ||
            codePoint == 0x200D ||
            codePoint == 0x20E3
    }

    private fun shouldRenderWithSystemGlyphs(
        text: CharSequence,
        start: Int,
        end: Int
    ): Boolean {
        var index = start.coerceAtLeast(0)
        val safeEnd = end.coerceAtMost(text.length)
        while (index < safeEnd) {
            val codePoint = Character.codePointAt(text, index)
            if (shouldRenderWithSystemGlyphs(codePoint)) {
                return true
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    private inner class EditorInputConnection : BaseInputConnection(this@CanvasCodeEditorView, true) {
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            if (readOnly) {
                return true
            }
            val normalized = text?.toString()?.replace("\r\n", "\n")?.replace('\r', '\n') ?: ""
            // 软键盘可能直接提交换行，必须与实体回车接受同一候选，且不再额外插入换行。
            if (normalized == "\n") return insertEditorNewline()
            val wasComposing = document.hasComposingRegion()
            if (normalized.length > 1 && '\n' in normalized && !wasComposing) {
                pasteEditorText(normalized)
            } else insertTypedText(normalized, finishComposition = true)
            return true
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            if (actionCode != EditorInfo.IME_ACTION_UNSPECIFIED && actionCode != EditorInfo.IME_ACTION_NONE &&
                actionCode != EditorInfo.IME_ACTION_DONE) return super.performEditorAction(actionCode)
            if (hasComposingText()) return false
            return insertEditorNewline()
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            if (readOnly) {
                return true
            }
            val normalized = text?.toString()?.replace("\r\n", "\n")?.replace('\r', '\n') ?: ""
            if (normalized == "\n") return insertEditorNewline()
            clearFolding()
            edgeBounce.cancel()
            diagnostics = emptyList()
            diagnosticDrawing = null
            diagnosticSnapshot = null
            document.setComposingText(normalized)
            requestHighlight()
            preferredColumnCells = null
            ensureCursorVisible()
            notifySelectionChanged()
            requestRender()
            updateCompletion()
            textChangedListener?.invoke(document.snapshot())
            return true
        }

        override fun finishComposingText(): Boolean {
            finishEditorComposition()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (readOnly) {
                return true
            }
            document.deleteSurroundingText(beforeLength, afterLength, CommentSyntaxRegistry.forLanguage(currentLanguage))
            onDocumentMutated()
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
            if (readOnly) {
                return true
            }
            document.deleteSurroundingCodePoints(beforeLength, afterLength, CommentSyntaxRegistry.forLanguage(currentLanguage))
            onDocumentMutated()
            return true
        }

        override fun sendKeyEvent(event: KeyEvent?): Boolean {
            if (event == null || !hostActive) return true
            // 输入法可以独立发送修饰键，抬键也必须处理，避免修饰键状态一直残留。
            if (updateModifierKeyState(event)) return true
            if (event.action != KeyEvent.ACTION_DOWN) return true
            if (handleKeyEvent(event)) {
                return true
            }
            return super.sendKeyEvent(event)
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            if (!document.hasComposingRegion() && start == document.selectionStart && end == document.selectionEnd) return true
            document.setSelection(start, end)
            preferredColumnCells = null
            ensureCursorVisible()
            notifySelectionChanged()
            requestRender()
            updateCompletion()
            return true
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence {
            val end = document.selectionEnd
            val start = (end - n).coerceAtLeast(0)
            return document.text().subSequence(start, end)
        }

        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence {
            val start = document.selectionEnd
            val end = (start + n).coerceAtMost(document.length())
            return document.text().subSequence(start, end)
        }

        override fun getSelectedText(flags: Int): CharSequence? {
            if (!document.hasSelection()) {
                return ""
            }
            val start = min(document.selectionStart, document.selectionEnd)
            val end = max(document.selectionStart, document.selectionEnd)
            return document.text().subSequence(start, end)
        }

        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText {
            return ExtractedText().apply {
                text = document.text()
                startOffset = 0
                selectionStart = document.selectionStart
                selectionEnd = document.selectionEnd
                partialStartOffset = -1
                partialEndOffset = -1
            }
        }

        override fun performContextMenuAction(id: Int): Boolean {
            return when (id) {
                android.R.id.copy -> {
                    copySelectionToClipboard()
                    true
                }

                android.R.id.cut -> {
                    cutSelectionToClipboard()
                    true
                }

                android.R.id.paste -> {
                    pasteFromClipboard()
                    true
                }

                android.R.id.selectAll -> {
                    document.selectAll()
                    notifySelectionChanged()
                    showSelectionMenu()
                    requestRender()
                    true
                }

                else -> super.performContextMenuAction(id)
            }
        }
    }

    private inner class RenderThread : Thread("CanvasCodeEditorRenderer") {
        @Volatile
        private var running = true

        fun finish() {
            running = false
            interrupt()
        }

        override fun run() {
            while (running) {
                if (!isDirty) {
                    synchronized(renderSignal) {
                        if (!running && !isDirty) {
                            return
                        }
                        try {
                            renderSignal.wait(24L)
                        } catch (_: InterruptedException) {
                            if (!running) {
                                return
                            }
                        }
                    }
                    continue
                }

                if (!holder.surface.isValid) {
                    synchronized(renderSignal) {
                        try {
                            renderSignal.wait(24L)
                        } catch (_: InterruptedException) {
                            if (!running) {
                                return
                            }
                        }
                    }
                    continue
                }

                val canvas =
                    runCatching {
                        holder.lockCanvas()
                    }.getOrNull()

                if (canvas != null) {
                    // Clear the flag before drawing: fling steps now arrive from the main thread
                    // while a frame may be in flight, and a request that lands mid-draw must
                    // survive to trigger the next frame instead of being wiped after the draw.
                    isDirty = false
                    try {
                        drawEditor(canvas)
                    } finally {
                        runCatching {
                            holder.unlockCanvasAndPost(canvas)
                        }
                    }
                }
            }
        }
    }
}
