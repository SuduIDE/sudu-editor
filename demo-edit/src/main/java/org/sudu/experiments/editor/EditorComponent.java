// todo: ctrl-left-right move by elements

package org.sudu.experiments.editor;

import org.sudu.experiments.*;
import org.sudu.experiments.diff.LineDiff;
import org.sudu.experiments.editor.worker.diff.DiffRange;
import org.sudu.experiments.editor.EditorUi.FontApi;
import org.sudu.experiments.editor.ui.colors.CodeLineColorScheme;
import org.sudu.experiments.editor.ui.colors.EditorColorScheme;
import org.sudu.experiments.editor.ui.colors.IdeaCodeColors;
import org.sudu.experiments.editor.ui.colors.MergeButtonsColors;
import org.sudu.experiments.fonts.FontDesk;
import org.sudu.experiments.input.*;
import org.sudu.experiments.math.*;
import org.sudu.experiments.parser.common.Pos;
import org.sudu.experiments.parser.common.TriConsumer;
import org.sudu.experiments.text.SplitText;
import org.sudu.experiments.ui.*;
import org.sudu.experiments.ui.window.View;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static org.sudu.experiments.editor.EditorConst.tabIndent;

public class EditorComponent extends View implements
    Focusable,
    MouseListener,
    FontApi,
    Model.EditorToModel,
    DiffRef
{

  UiContext context;
  WglGraphics g;
  EditorUi ui;

  boolean forceMaxFPS = false;
  Runnable[] debugFlags = new Runnable[10];
  static final boolean dumpFontsOnResize = false;
  static final boolean debugDiffMap = false;
  static final boolean drawLineNumbersFrame = false;
  public static final boolean debugDiffModel = false;


  final Caret caret = new Caret();
  int caretPosX;
  // this is line number in view coordinates
  // it must be equals to model.caretLine if no line remapping enabled
  // int caretLine;

  boolean hasFocus;

  float fontVirtualSize = EditorConst.DEFAULT_FONT_SIZE;
  String fontFamilyName = EditorConst.FONT;
  FontDesk font;
  final FontDesk[] fonts;
  int lineHeight, scrollBarWidth;

  Model model = new Model();
  EditorRegistrations registrations = new EditorRegistrations();
  EditorColorScheme colors;
  CodeLineColorScheme codeLineColors;
  MergeButtonsColors mbColors;

  // render cache
  CodeLineRenderer[] lines = new CodeLineRenderer[0];
  int firstLineRendered, lastLineRendered;

  // layout
  // left:  | scroll | vLineTextOffset - xOffset | xOffset + text | vLine | merge buttons | line numbers |
  // right: | line numbers | merge buttons | vLine | vLineTextOffset - xOffset | xOffset + text |

  static final int vLineWDp = 1;
  static final int vLineTextOffsetDp = 10;
  static final int codeMapWidthDp = 15;
  static final float scrollBarWidthDp = 12;

  int textBaseX, textViewWidth;
  int vLineX, vLineW;
  int vLineTextOffset;
  int xOffset = CodeLineRenderer.initialOffset;

  V2i vLineSize = new V2i();

  ScrollBar vScroll = new ScrollBar();
  ScrollBar hScroll = new ScrollBar();

  int fullWidth = 0;

  boolean renderBlankLines = true;
  int scrollDown, scrollUp;
  boolean drawTails = true;
  boolean drawGap = true;
  boolean drawTextFrame = false;
  boolean printResolveTime = true;
  boolean vScrollVisible = true;
  // The overview strip is drawn only when a diff model is set. Callers can
  // hide it; the width it occupied is then returned to the text.
  boolean codeMapVisible = true;

  // line numbers
  LineNumbersComponent lineNumbers = new LineNumbersComponent();
  MergeButtons mergeButtons;

  public boolean readonly = false;
  boolean mirrored = false;
  boolean enableDiffAligning = false;
  private ExternalHighlights externalHighlights;

  Consumer<String> onError = System.err::println;
  IntConsumer hScrollListener;
  IntConsumer vScrollListener;
  IntConsumer vScrollObserver;
  IntConsumer caretLineObserver;
  int lastNotifiedCaretLine = -1;
  Consumer<EditorComponent> fullFileLexedListener;
  TriConsumer<EditorComponent, Integer, Integer> iterativeParseFileListener;
  TriConsumer<EditorComponent, Diff, Boolean> updateModelOnDiffListener;
  Consumer<EditorComponent> onDiffMadeListener;
  Supplier<UndoBuffer> getUndoBuffer;
  int vScrollPos = 0;
  int hScrollPos = 0;

  final ClrContext lrContext;
  InputListeners.KeyHandler onKey;

  boolean buildCodeMapRequest;
  GL.Texture codeMap;
  final V2i codeMapSize = new V2i();
  int[] codeMapViewToDoc;

  CodeLineMapping docToView = new CodeLineMapping.Id(model);
  IntConsumer compactModeActions;
  int[] viewToDocMap = new int[0];
  int hoveredCollapsedRegion = -1;

  private int frameId;

  EditorSyncPoints syncPoints;
  private final V2i lastMouseDownPos = new V2i(-1, -1);
  private boolean disableParser = EditorConst.DEFAULT_DISABLE_PARSER;
  private int numDigits;

  public EditorComponent(EditorUi ui) {
    this.context = ui.windowManager.uiContext;
    this.g = context.graphics;
    this.ui = ui;
    lrContext = new ClrContext(context.cleartype);
    fonts = lrContext.fonts;

    debugFlags[1] = this::toggleBlankLines;
    debugFlags[2] = this::toggleTails;
    debugFlags[3] = this::toggleXOffset;
    debugFlags[4] = this::toggleMirrored;
    debugFlags[5] = () -> drawGap = !drawGap;
    debugFlags[6] = () -> printResolveTime = !printResolveTime;
    debugFlags[8] = () -> drawTextFrame = !drawTextFrame;

    model.attachEditor(this, window().worker());
  }

  /*Disposable*/ void registerMouse(InputListeners input) {
    InputListeners.ScrollHandler onScroll = this::onScroll;
    input.onMouse.add(this);
    input.onScroll.add(onScroll);
//    return () -> {
//      input.onMouse.remove(this);
//      input.onScroll.remove(onScroll);
//    };
  }

  @Override
  public void setPosition(V2i pos, V2i size, float newDpr) {
    boolean dprChange = dpr != newDpr;
    super.setPosition(pos, size, newDpr);
    if (dprChange) {
      doChangeFont(fontFamilyName, fontVirtualSize);
      lrContext.setDpr(dpr);
    } // else // internalLayout happens inside doChangeFont, no need to do it twice
    internalLayout();
  }

  public void setScrollListeners(IntConsumer hListener, IntConsumer vListener) {
    hScrollListener = hListener;
    vScrollListener = vListener;
  }

  public void setFullFileLexedListener(Consumer<EditorComponent> listener) {
    fullFileLexedListener = listener;
  }

  public void setIterativeParseFileListener(TriConsumer<EditorComponent, Integer, Integer> listener) {
    iterativeParseFileListener = listener;
  }

  public void setUpdateModelOnDiffListener(TriConsumer<EditorComponent, Diff, Boolean> listener) {
    updateModelOnDiffListener = listener;
  }

  public void setOnDiffMadeListener(Consumer<EditorComponent> listener) {
    onDiffMadeListener = listener;
  }

  public void setGetUndoBuffer(Supplier<UndoBuffer> getUndoBuffer) {
    this.getUndoBuffer = getUndoBuffer;
  }

  private void internalLayout() {
    if (debugDisposed)
      System.err.println("internalLayout called on disposed view");
    vLineW = toPx(vLineWDp);
    vLineTextOffset = toPx(vLineTextOffsetDp);
    scrollBarWidth = toPx(scrollBarWidthDp);

    boolean hasMerge = mergeButtons != null;
    int mergeWidth = hasMerge ? mergeWidth() : 0;

    numDigits = Numbers.numDecimalDigits(Math.max(1, model.document.maxLineNumber));
    int lineNumbersWidth = lineNumbers.measureDigits(
        numDigits, g.mCanvas, dpr);

    textBaseX = mirrored
        ? vLineTextOffset + scrollBarWidth
        : lineNumbersWidth + mergeWidth + vLineW + vLineTextOffset;

    vLineX = pos.x + (mirrored
        ? size.x - vLineW - mergeWidth - lineNumbersWidth
        : lineNumbersWidth + mergeWidth);

    int textX1 = mirrored
        ? size.x - vLineW - lineNumbersWidth - mergeWidth : size.x;
    // The overview ruler sits on the outer edge. Keep the text out of that
    // strip so a translucent map color composites over the editor background
    // instead of the glyphs.
    int mapW = diffMapWidth();
    if (mirrored) textBaseX = Math.max(textBaseX, mapW);
    else textX1 -= mapW;

    textViewWidth = Math.max(1, textX1 - textBaseX);

    int lineNumbersX = mirrored
        ? pos.x + size.x - lineNumbersWidth
        : pos.x;

    int lnWidth = Math.min(lineNumbersWidth, size.x);
    lineNumbers.setPosition(lineNumbersX, pos.y, lnWidth, size.y, dpr);
    if (hasMerge) {
      int mergeX = mirrored ? lineNumbersX - mergeWidth
          : pos.x + lineNumbersWidth;
      mergeButtons.setPosition(mergeX, pos.y, mergeWidth, size.y, dpr);
      mergeButtons.setScrollPos(vScrollPos);
    }

    if (dumpFontsOnResize) DebugHelper.dumpFontsSize(g);
    caret.setWidth(toPx(Caret.defaultWidth));

    codeMapSize.x = Math.min(size.x, toPx(codeMapWidthDp));
    codeMapSize.y = size.y;
    if (codeMapShown() && size.y > 0) {
      if (codeMap == null || codeMap.height() != size.y)
        buildDiffMap();
    }
  }

  private int sinX0() {
    return pos.x + textBaseX - vLineTextOffset;
  }

  private int sinX1() {
    return mirrored ? vLineX : pos.x + size.x;
  }

  private void toggleBlankLines() {
    renderBlankLines = !renderBlankLines;
    Debug.consoleInfo("renderBlankLines = " + renderBlankLines);
  }

  public void onFocusGain() {
    hasFocus = true;
    startBlinking();
  }

  public void onFocusLost() {
    hasFocus = false;
  }

  public boolean isFocused() {
    return hasFocus;
  }

  private void startBlinking() {
    caret.startDelay(window().timeNow());
  }

  private void undoLastDiff(boolean isRedo) {
    if (selection().isAreaSelected()) setSelectionToCaret();
    var caretDiff = getUndoBuffer().undoLastDiff(model.document, isRedo);
    if (caretDiff == null) return;
    var caretReturn = isRedo ? caretDiff.caretAfter : caretDiff.caretBefore;
    setCaretLinePos(caretReturn.x, caretReturn.y, false);
    updateDocumentDiffTimeStamp();
    onDiffMade();
  }

  public void setTheme(EditorColorScheme theme) {
    colors = theme;
    codeLineColors = colors.editorCodeLineScheme();
    // the scheme (and its explicit-color palette) is a new instance, so tokens
    // that carry explicit colors must resolve against it again
    model.reapplyDocumentTokens();
    if (colors != null)
      mbColors = colors.codeDiffMergeButtons();
    caret.setColor(theme.editor.cursor);
    vScroll.setColor(theme.editor.scrollBarLine, theme.editor.scrollBarBg);
    hScroll.setColor(theme.editor.scrollBarLine, theme.editor.scrollBarBg);
    if (!theme.editorFont.equals(fontFamilyName, fontVirtualSize)) {
      changeFont(theme.editorFont.familyName, theme.editorFont.size);
    }
    if (codeMap != null)
      buildDiffMap();
  }

  void toggleXOffset() {
    xOffset = (xOffset + 3) % 6;
    for (var line: lines) {
      line.setXOffset(xOffset);
      if (line.line != null) line.line.contentDirty = true;
    }
  }

  void toggleTails() {
    drawTails ^= true;
    Debug.consoleInfo("drawTails = " + drawTails);
  }

  public void setMirrored(boolean b) {
    mirrored = b;
  }

  public void setEnableDiffAligning(boolean enableDiffAligning) {
    this.enableDiffAligning = enableDiffAligning;
  }

  void toggleMirrored() {
    mirrored = !mirrored;
    if (mergeButtons != null && lineHeight != 0)
      setMergeButtonsFont();
    internalLayout();
  }

  private void toggleTopTextRenderMode() {
    CodeLineRenderer.useTop = !CodeLineRenderer.useTop;
    Debug.consoleInfo("CodeLineRenderer.useTop = " + CodeLineRenderer.useTop);
    invalidateFont();
  }

  public void increaseFont() {
    changeFont(lrContext.font.name, fontVirtualSize + 1);
  }

  public void decreaseFont() {
    if (fontVirtualSize <= EditorConst.MIN_FONT_SIZE) return;
    changeFont(lrContext.font.name, fontVirtualSize - 1);
  }

  void moveDown() {
    scrollDown = switchScroll(scrollDown);
    scrollUp = 0;
  }

  void moveUp() {
    scrollUp = switchScroll(scrollUp);
    scrollDown = 0;
  }

  private int switchScroll(int scrollValue) {
    return (scrollValue + 4) % 20;
  }

  void stopMove() {
    scrollUp = scrollDown = 0;
  }

  public float getFontVirtualSize() {
    return fontVirtualSize;
  }

  public String getFontFamily() {
    return fontFamilyName;
  }

  private void setFont(String name, float pixelSize) {
    lrContext.setFonts(name, pixelSize, g);
    font = lrContext.font;
    lineHeight = lrContext.setLineHeight(EditorConst.LINE_HEIGHT_MULTI, g);
    caret.setHeight(lrContext.font.caretHeight(lineHeight));

    if (false) Debug.consoleInfo("editor font: " + name + " " + pixelSize
//        + ", ascent+descent = " + lrContext.font.lineHeight()
        + ", lineHeight = " + lineHeight
        /* + ", caretHeight = " + caret.height() */ );

    if (CodeLineRenderer.useTop) {
      Debug.consoleInfo("font.topBase(lineHeight) = "
          + lrContext.font.topBase(lineHeight));
    }
  }

  public void changeFont(String name) {
    changeFont(name, getFontVirtualSize());
  }

  @Override
  public void setFontPow(float p) {
    context.setFontPow(p);
  }

  public void changeFont(String name, float virtualSize) {
    if (context.dpr != 0) {
      doChangeFont(name, virtualSize);
      window().repaint();
    }
    fontVirtualSize = virtualSize;
    fontFamilyName = name;
  }

  @Override
  public void onTextRenderingSettingsChange() {
    lrContext.enableCleartype(context.cleartype, g);
    CodeLineRenderer.makeContentDirty(lines);

    lineNumbers.dispose();
    if (mergeButtons != null) {
      mergeButtons.onTextRenderingSettingsChange();
    }
    updateLineNumbersFont();
  }

  private void doChangeFont(String name, float virtualSize) {
    float newPixelFontSize = virtualSize * dpr;
    float oldPixelFontSize = lrContext.fontSize();
    if (newPixelFontSize != oldPixelFontSize || !Objects.equals(name, fontFamilyName)) {
      lineNumbers.dispose();
      invalidateFont();
      setFont(name, newPixelFontSize);
      recomputeCaretPosY();
      if (mergeButtons != null)
        setMergeButtonsFont();
      updateLineNumbersFont();
      internalLayout();
      adjustEditorScrollToCaret();
    }
  }

  private void invalidateFont() {
//    Debug.consoleInfo("invalidateFont");

    CodeLineRenderer.disposeLines(lines);
    model.document.invalidateFont();
  }

  boolean debugDisposed = false;

  public void dispose() {
    debugDisposed = true;
    dpr = 0;
    size.set(0,0);
    clearCodeMap();
    CodeLineRenderer.disposeLines(lines);
    lrContext.dispose();
    lineNumbers.dispose();
    mergeButtons = Disposable.assign(mergeButtons, null);
    model.removeGetUndoBuffer(getUndoBuffer);
    model.detachEditor(this);
    context = null;
    g =  null;
    ui = null;
  }

  int editorVirtualHeight() {
    return (getNumLines() + EditorConst.BLANK_LINES) * lineHeight;
  }

  public int maxVScrollPos() {
    return Math.max(editorVirtualHeight() - size.y, 0);
  }

  int maxHScrollPos() {
    return Math.max(fullWidth - textViewWidth, 0);
  }

  public int editorHeight() {
    return size.y;
  }

  private int iterativeVersion;

  public boolean update(double timestamp) {
    if (model.document.needReparse(timestamp) && iterativeVersion != model.document.currentVersion) {
      iterativeVersion = model.document.currentVersion;
      iterativeParsing();
    }

    if (lineHeight != 0) parseViewport();

    int newVScrollPos = clampScrollPos(vScrollPos + scrollDown  -  scrollUp,
        maxVScrollPos());
    boolean scrollMoving = vScrollPos != newVScrollPos;
    if (scrollMoving) setScrollPosY(newVScrollPos);

    // repaint only if caret blinking
    // or animation in progress
    return (caret.update(timestamp) && hasFocus) || scrollMoving
        // || replaceCurrentLine
        || forceMaxFPS;
  }

  void setScrollPosX(int hPos) {
    if (setHScrollPosSilent(hPos) && hScrollListener != null) {
      hScrollListener.accept(hScrollPos);
    }
  }

  void setScrollPosY(int vPos) {
    setScrollPosY(vPos, true);
  }

  void setScrollPosY(int vPos, boolean notifyObserver) {
    int delta = vPos - getVScrollPos();
    if (setVScrollPosSilent(vPos)) {
      notifyVScroll(delta, notifyObserver);
    }
  }

  /**
   * Registers an observer notified with the absolute vertical scroll position
   * (in device pixels) on every user driven scroll: wheel, scrollbar drag,
   * keyboard paging, caret reveal and programmatic {@link #setVScrollPos}.
   *
   * Unlike {@link #setScrollListeners}, this does not take over the listener
   * used for diff pane synchronization, and reports the absolute position
   * rather than a delta.
   */
  public void setVScrollObserver(IntConsumer observer) {
    this.vScrollObserver = observer;
  }

  /**
   * Shows or hides the vertical scroll bar.
   *
   * When hidden the bar is neither drawn nor hit-tested, and the pointer cursor
   * is not shown there. Wheel, keyboard and programmatic scrolling still work,
   * so the position can be driven from outside (e.g. synced with another view).
   *
   * Layout is left unchanged, so the space the bar occupied is not reclaimed:
   * <ul>
   *   <li>non-mirrored: the bar overlays the right edge of the text, so after
   *   hiding it clicks in that strip reach the text;</li>
   *   <li>mirrored: the bar sits in a left inset reserved by {@code textBaseX},
   *   so hiding it leaves that gutter empty and clicks there do not reach the
   *   text. Mirrored editors are not exposed through the JS API, so this is not
   *   reachable today; reclaiming the inset would require {@code internalLayout}
   *   to skip it while the bar is hidden.</li>
   * </ul>
   */
  public void setVScrollVisible(boolean visible) {
    if (vScrollVisible == visible) return;
    vScrollVisible = visible;
    if (context != null) window().repaint();
  }

  /**
   * Shows or hides the overview code map.
   *
   * The map is the colored strip of inserted, deleted and edited lines. It is
   * drawn only when a diff model is set, so hiding it on an editor without one
   * has no visible effect until a diff model arrives.
   *
   * When hidden the strip is not drawn and the map itself takes no mouse
   * input. The width it occupied is returned to the text. The vertical
   * scrollbar still sits on that outer edge and still receives clicks when
   * the document is taller than the viewport, as it does with no diff model.
   * Default is visible.
   */
  public void setCodeMapVisible(boolean visible) {
    if (codeMapVisible == visible) return;
    boolean hadStrip = codeMapShown();
    int oldTextWidth = textViewWidth;
    codeMapVisible = visible;
    if (dpr != 0) {
      internalLayout();
      // The text column changes width only when a diff model is present.
      if (hadStrip != codeMapShown())
        adjustHScrollAfterTextWidthChange(oldTextWidth);
    }
    if (context != null) window().repaint();
  }

  /**
   * Registers an observer notified with the caret's document line whenever it
   * moves to a different line: arrow keys, Home/End, Page Up/Down, mouse click
   * and drag, goto definition/declaration, and {@link #setCaretLinePos}.
   *
   * Only line changes are reported, so a listener tracking "which line is the
   * caret on" is not woken up for every character typed.
   *
   * The line is 0-based, matching {@link Model#caretLine}; add one for the
   * 1-based line numbers the JS API reports.
   */
  public void setCaretLineObserver(IntConsumer observer) {
    this.caretLineObserver = observer;
    // force the next move to notify, even if it lands on the same line the
    // previous observer saw
    lastNotifiedCaretLine = -1;
  }

  /**
   * Notifies the caret observer, but only when the caret actually changed line.
   */
  private void notifyCaretLine() {
    if (caretLineObserver == null) return;
    if (model.caretLine == lastNotifiedCaretLine) return;
    lastNotifiedCaretLine = model.caretLine;
    caretLineObserver.accept(model.caretLine);
  }

  @Override
  public boolean setHScrollPosSilent(int hPos) {
    int newHPos = clampScrollPos(hPos, maxHScrollPos());
    boolean change = newHPos != hScrollPos;
    if (change) hScrollPos = newHPos;
    return change;
  }

  @Override
  public boolean setVScrollPosSilent(int vPos) {
    int newVPos = clampScrollPos(vPos, maxVScrollPos());
    boolean change = newVPos != vScrollPos;
    if (change) {
      vScrollPos = newVPos;
      model.vScrollLine = (double) vScrollPos / lineHeight;
    }
    return change;
  }

  public int getVScrollPos() {
    return vScrollPos;
  }

  /**
   * Sets the vertical scroll position from code, clamped to the valid range,
   * and notifies both the diff sync listener and the scroll observer.
   * Prefer this over {@link #setVScrollPosSilent} when the change should be
   * visible to external scroll observers.
   *
   * @return whether the position actually changed
   */
  public boolean setVScrollPos(int vPos) {
    int oldVScrollPos = vScrollPos;
    if (setVScrollPosSilent(vPos)) {
      return notifyVScroll(vScrollPos - oldVScrollPos, true);
    }
    return false;
  }

  /**
   * Notifies the diff sync listener and, when {@code notifyObserver} is true,
   * the scroll observer of an already applied vertical scroll change.
   *
   * @param notifyObserver whether to call the observer registered with
   *                       {@link #setVScrollObserver}
   * @return true if the position had changed, i.e. there was something to notify
   */
  private boolean notifyVScroll(int delta, boolean notifyObserver) {
    if (vScrollListener != null) {
      vScrollListener.accept(delta);
    }
    if (notifyObserver && vScrollObserver != null) {
      vScrollObserver.accept(vScrollPos);
    }
    return true;
  }

  private boolean notifyVScrollObserver() {
    if (vScrollObserver != null) {
      vScrollObserver.accept(vScrollPos);
    }
    return true;
  }

  @Override
  public V2i minimalSize() {
    return new V2i(lineNumbers.width() + vLineW + vLineTextOffset, lineHeight);
  }

  @Override
  public int lineHeight() { return lineHeight; }

  /**
   * Font size the editor rasterizes text with, in device pixels.
   *
   * This is the {@link FontDesk} size the glyphs were actually rendered at, not
   * a value recomputed from the virtual font size and the device pixel ratio.
   *
   * 0 before the editor has resolved its font.
   */
  public float fontSize() { return lrContext.fontSize(); }

  @Override
  public void draw(WglGraphics g) { paint(); }

  public void paint() {
    frameId++;
    int cacheLines = Numbers.iDivRoundUp(size.y, lineHeight) + EditorConst.MIN_CACHE_LINES;
    if (lines.length < cacheLines) {
      lines = CodeLineRenderer.allocRenderLines(
          cacheLines, lines, lrContext,
          firstLineRendered, lastLineRendered, model.document);
    }

    g.enableBlend(false);
    g.enableScissor(pos, size);

    int firstLine = getFirstLine();
    int lastLine = getLastLine() + 1;

    firstLineRendered = firstLine;
    lastLineRendered = lastLine;

    LineDiff[] diffModel = model.diffModel;
    int rightPadding = toPx(EditorConst.RIGHT_PADDING);

    if (viewToDocMap.length < (lastLine - firstLine))
      viewToDocMap = new int[lastLine - firstLine];

    // probably redundant call to docToView.length()
    int lastViewLine = Math.min(lastLine, docToView.length());
    docToView.viewToDocLines(firstLine, lastViewLine, viewToDocMap);
    int fullWidth = 0;

    for (int i = firstLine; i < lastViewLine; i++) {
      int lineIndex = viewToDocMap[i - firstLine];
      if (lineIndex < 0) continue;

      CodeLine cLine = model.document.lines[lineIndex];
      CodeLineRenderer line = lineRenderer(i);

      int yPosition = lineHeight * i - vScrollPos;
      int lineMeasure = line.updateTexture(
          cLine, g, lineHeight, textViewWidth, hScrollPos,
          lineIndex, i % lines.length);

      fullWidth = Math.max(fullWidth, lineMeasure + rightPadding);

      line.draw(
          pos.y + yPosition, pos.x + textBaseX, g,
          textViewWidth, lineHeight, hScrollPos,
          codeLineColors, model, lineIndex, true,
          null, null);
    }

    this.fullWidth = fullWidth;

    drawTails(firstLine, lastViewLine, pos.x + textBaseX, diffModel);

    // draw bottom 5 invisible lines
    if (renderBlankLines) {
      int yPosition = lineHeight * lastViewLine - vScrollPos;
      drawDocumentBottom(yPosition);
    }

    drawVerticalLine();

    if (!mirrored && drawGap)
      drawFromLineToText(firstLine, lastViewLine);

    boolean hasCollapsedRegions = CodeLineMapping.hasCollapsedRegions(
        viewToDocMap, lastViewLine - firstLine);
    if (hasCollapsedRegions)
      drawCompacted(firstLine, lastViewLine);

    drawCaret();

    if (codeMapShown() && (buildCodeMapRequest || codeMap != null))
      drawCodeMap();
    layoutScrollbar();
    drawScrollBar();

    g.disableScissor();

    drawLineNumbers(firstLine, lastLine);
    if (mergeButtons != null) {
      mergeButtons.setScrollPos(vScrollPos);
      mergeButtons.draw(
          firstLine, lastLine - 1, model.caretLine,
          g, mbColors, lrContext, viewToDocMap);
    }

    if (drawTextFrame)
      drawTextAreaFrame();
    if (drawLineNumbersFrame)
      WindowPaint.drawInnerFrame(
          g, lineNumbers.size, lineNumbers.pos,
          IdeaCodeColors.Dark.error, 1, lrContext.size);

//    g.checkError("paint complete");
    if (0>1) {
      String s = "fullMeasure:" + CodeLine.cacheMiss + ", cacheHits: " + CodeLine.cacheHits;
      Debug.consoleInfo(s);
      CodeLine.cacheMiss = CodeLine.cacheHits = 0;
    }
  }

  void drawCompacted(int firstLine, int lastLine) {
    int x0 = sinX0();
    V2i sizeTmp = context.v2i1;
    g.enableBlend(true);
    sizeTmp.set(sinX1() - x0, lineHeight);
    for (int i = firstLine; i < lastLine; i++) {
      int lineIndex = viewToDocMap[i - firstLine];
      if (lineIndex < CodeLineMapping.outOfRange) {
        int yPosition = lineHeight * i - vScrollPos;
        boolean hover = hoveredCollapsedRegion == CodeLineMapping.regionIndex(lineIndex);
        g.drawSin(x0, pos.y + yPosition, sizeTmp,
            x0,pos.y + yPosition + lineHeight * 0.5f,
            hover ? lrContext.collapseSinBold : lrContext.collapseSin,
            codeLineColors.collapseWaveColor(), 0);
      }
    }
    g.enableBlend(false);
  }

  void drawTextAreaFrame() {
    context.v2i1.set(pos.x + textBaseX, pos.y);
    context.v2i2.set(textViewWidth, size.y);
    var color = IdeaCodeColors.Dark.error;
    WindowPaint.drawInnerFrame(
        g, context.v2i2, context.v2i1, color, 1, lrContext.size
    );
  }

  void drawTails(
      int firstLine, int lastViewLine,
      int xPos, LineDiff[] diffModel
  ) {
    V2i sizeTmp = context.v2i1;
    for (int i = firstLine; i < lastViewLine; i++) {
      int lineIndex = viewToDocMap[i - firstLine];
      int yPosition = lineHeight * i - vScrollPos;
      V4f tailColor = colors.editor.bg;

      if (lineIndex < 0) {
        if (lineIndex == CodeLineMapping.outOfRange && enableDiffAligning) {
          sizeTmp.set(textViewWidth + xOffset, lineHeight);
          g.drawRect(xPos - xOffset, pos.y + yPosition,
              sizeTmp, colors.editor.bg);
        } else if (lineIndex != CodeLineMapping.outOfRange) {
          sizeTmp.set(textViewWidth + xOffset, lineHeight);
          g.drawRect(xPos - xOffset, pos.y + yPosition,
              sizeTmp, tailColor);
        }
        continue;
      }
      CodeLineRenderer line = lineRenderer(i);
      boolean isTailSelected = selection().isTailSelected(lineIndex);

      if (isTailSelected) {
        tailColor = colors.editor.selectionBg;
      } else {
        var dm = diffModel != null && lineIndex < diffModel.length
            ? diffModel[lineIndex] : null;
        if (dm != null) {
          boolean isBlank = model.document.line(lineIndex).totalStrLength == 0;
          int continued = LineDiff.editedDelInsTailType(diffModel, lineIndex, isBlank);
          int type = continued != 0 ? continued : dm.type;
          tailColor = model.caretLine == lineIndex && continued == 0
              ? codeLineColors.currentLineDiffColor(type)
              : colors.codeDiffBg.getDiffColor(colors, type);
        } else if (model.caretLine == lineIndex) {
          tailColor = colors.editor.currentLineBg;
        }
      }
      if (drawTails)
        line.drawTail(g, xPos, pos.y + yPosition, lineHeight,
          sizeTmp, hScrollPos, textViewWidth, tailColor);
    }
  }

  private void drawCaret() {
    if (hasFocus && caret.state) {
      int caretVerticalOffset = (lineHeight - caret.height()) / 2;
      int caretX = caretPosX - hScrollPos - caret.width() / 2;
      int viewLine = docToView.docToViewCursor(model.caretLine);
      if (viewLine >= 0) {
        caret.setPos(textBaseX + caretX,
            caretVerticalOffset + viewLine * lineHeight - vScrollPos);
        if (caretX >= -caret.width() / 2 && caret.needsPaint(size)) {
          caret.paint(g, pos);
        }
      }
    }
  }

  private void drawCodeMap() {
    if (buildCodeMapRequest) {
      buildDiffMapTexture();
      buildCodeMapRequest = false;
    }
    if (codeMap == null) return;
    // Text stops before this strip. Fill it with the editor background first,
    // then composite the map. Unchanged rows stay transparent.
    V2i strip = context.v2i1;
    strip.set(codeMapSize.x, size.y);
    g.enableBlend(false);
    g.drawRect(codeMapX(), codeMapY(), strip, colors.editor.bg);
    g.enableBlend(true);
    g.drawRect(codeMapX(), codeMapY(), codeMapSize, codeMap);
  }

  private boolean codeMapShown() {
    return codeMapVisible && model.hasDiffModel();
  }

  private int diffMapWidth() {
    return codeMapShown() ? Math.min(size.x, toPx(codeMapWidthDp)) : 0;
  }

  /**
   * How much {@code shown} reduces {@link #textViewWidth}. Line-number width
   * is not included: a mirrored editor only loses columns when the strip is
   * wider than the left gutter.
   */
  private int codeMapTextInset(boolean shown) {
    if (!shown) return 0;
    int mapW = Math.min(size.x, toPx(codeMapWidthDp));
    if (!mirrored) return mapW;
    int gutter = toPx(vLineTextOffsetDp) + toPx(scrollBarWidthDp);
    return Math.max(0, mapW - gutter);
  }

  private int codeMapX() {
    return pos.x + (mirrored ? 0 : size.x - codeMapSize.x);
  }

  private int codeMapY() {
    return pos.y;
  }

  private void drawFromLineToText(int firstLine, int lastLine) {
    LineDiff[] diffModel = model.diffModel;
    int xPos0 = textBaseX - vLineTextOffset;
    int xPos1 = textBaseX - xOffset;
    V2i size = context.v2i1;
    size.set(xPos1 - xPos0, lineHeight);

    for (int i = firstLine; i < lastLine; i++) {
      int lineIndex = viewToDocMap[i - firstLine];
      if (lineIndex < 0) {
        if (enableDiffAligning && lineIndex == CodeLineMapping.outOfRange) {
          int yPosition = lineHeight * i - vScrollPos;
          g.drawRect(pos.x + xPos0, pos.y + yPosition, size, colors.editor.bg);
        }
        continue;
      }

      LineDiff currentLineModel = diffModel != null && lineIndex < diffModel.length
          ? diffModel[lineIndex] : null;

      if (model.caretLine == lineIndex || currentLineModel != null) {
        int type = currentLineModel != null ? currentLineModel.type : 0;
        V4f c = model.caretLine == lineIndex
            ? codeLineColors.currentLineDiffColor(type)
            : type != 0
                ? colors.codeDiffBg.getDiffColor(colors, type)
                : colors.editor.currentLineBg;
        int yPosition = lineHeight * i - vScrollPos;
        g.drawRect(pos.x + xPos0,pos.y + yPosition, size, c);
      }
    }
  }

  private void drawLineNumbers(int firstLine, int lastLine) {
    if (viewToDocMap.length == 0) return;
    lineNumbers.beginDraw(g, frameId);

    Document doc = model.document;
    int runView = -1, runN = 0, runDoc = -1, runCount = 0, runBank = -1, runColorDoc = -1;
    for (int view = firstLine; view < lastLine; view++) {
      int docLine = viewToDocMap[view - firstLine];
      if (docLine < 0) {
        flushNumberRun(runView, runN, runCount, runDoc);
        runCount = 0;
        int y0 = view * lineHeight - vScrollPos;
        lineNumbers.drawEmptyLines(y0, y0 + lineHeight, g, colors.editor.bg);
        continue;
      }
      int N = doc.resolveLineNumber(docLine);
      if (N < 1) {
        flushNumberRun(runView, runN, runCount, runDoc);
        runCount = 0;
        int y0 = view * lineHeight - vScrollPos;
        lineNumbers.drawEmptyLines(y0, y0 + lineHeight, g, colors.getDiffColor(lineNumbers.colors(), docLine));
        continue;
      }
      int bank = ((N - 1) / LineNumbersTexture.numberOfLines) * LineNumbersTexture.numberOfLines;
      boolean canBatch = runCount > 0
          && bank == runBank
          && N == runN + runCount
          && sameGutterColor(runColorDoc, docLine);
      if (!canBatch) {
        flushNumberRun(runView, runN, runCount, runDoc);
        runView = view;
        runN = N;
        runDoc = docLine;
        runCount = 1;
        runBank = bank;
        runColorDoc = docLine;
      } else {
        runCount++;
      }
    }
    flushNumberRun(runView, runN, runCount, runDoc);

    int viewCursor = docToView.docToView(model.caretLine);
    if (viewCursor >= 0 && viewCursor >= firstLine && viewCursor < lastLine) {
      int caretN = doc.resolveLineNumber(model.caretLine);
      lineNumbers.drawCaretLine(-vScrollPos,
          viewCursor, model.caretLine, caretN, colors, g);
    }
    int endOfDocument = lastLine * lineHeight - vScrollPos;
    if (endOfDocument < lineNumbers.pos.y + lineNumbers.size.y)
      lineNumbers.drawEmptyLines(endOfDocument, g, colors);
    lineNumbers.endDraw(g);
  }

  private void flushNumberRun(int runView, int runN, int runCount, int runDoc) {
    if (runCount <= 0) return;
    int y = runView * lineHeight - vScrollPos;
    lineNumbers.drawNumberRun(y, runN, runCount, runDoc, colors, g);
  }

  private boolean sameGutterColor(int docA, int docB) {
    byte[] c = lineNumbers.colors();
    byte ca = docA >= 0 && docA < c.length ? c[docA] : 0;
    byte cb = docB >= 0 && docB < c.length ? c[docB] : 0;
    return ca == cb;
  }

  private void drawLnSegment(int l0, int l0Value, int l1) {
    int l0y = l0 * lineHeight - vScrollPos;
    if (l0Value < 0) {
      int l1y = l1 * lineHeight - vScrollPos;
      lineNumbers.drawEmptyLines(l0y, l1y, g, colors.editor.bg);
    } else {
      lineNumbers.drawRange(l0y, l0Value, l0Value + l1 - l0, g, colors);
    }
  }

  public int getNumLines() {
    return docToView.length();
  }

  public int getFirstLine() {
    return Math.min(vScrollPos / lineHeight, getNumLines() - 1);
  }

  public int getLastLine() {
    return Math.min((vScrollPos + editorHeight() - 1) / lineHeight, getNumLines() - 1);
  }

  public int lineToPos(int line) {
    return lineHeight * line - vScrollPos + pos.y;
  }

  public V2i pos() { return pos; }
  public V2i size() { return size; }

  @Override
  public int getSyncLineWidth() {
    return lineNumbers.width() + mergeButtons.size.x;
  }

  private void updateLineNumbersFont() {
    lineNumbers.setFont(lrContext.font, lineHeight, lrContext.cleartype);
  }

  private CodeLineRenderer lineRenderer(int i) {
    return lines[i % lines.length];
  }

  boolean handleTab(boolean shiftPressed) {
    if (shiftPressed) return handleShiftTabOp();
    else return handleTabOp();
  }

  private boolean handleTabOp() {
    if (selection().isAreaSelected()) {
      Pos left = selection().getLeftPos();
      Pos right = selection().getRightPos();
      int size = right.line - left.line + 1;
      int[] lines = new int[size];
      String[] changes = new String[size];
      int i = 0;
      for (int l = left.line; l <= right.line; l++) {
        lines[i] = l;
        changes[i++] = tabIndent;
      }
      tabDiffHandler(lines, false, changes, model.getCaretPos());
      left.charPos += tabIndent.length();
      right.charPos += tabIndent.length();
      setCaretPosWithSelection(model.caretCharPos + tabIndent.length());
      updateDocumentDiffTimeStamp();
    } else {
      handleInsert(tabIndent);
    }
    return true;
  }

  private boolean handleShiftTabOp() {
    if (selection().isAreaSelected()) {
      shiftTabSelection();
    } else {
      CodeLine codeLine = model.document.lines[model.caretLine];
      if (codeLine.elements.length > 0) {
        String indent = calculateTabIndent(codeLine);
        if (indent == null) return true;
        model.document.makeDiffWithCaretReturn(
            model.caretLine, 0, true, indent
        );
        codeLine.delete(0, indent.length());
        setCaretPosWithSelection(model.caretCharPos - indent.length());
      }
    }
    updateDocumentDiffTimeStamp();
    return true;
  }

  private void shiftTabSelection() {
    Pos left = selection().getLeftPos();
    Pos right = selection().getRightPos();
    int initSize = right.line - left.line + 1;
    int[] lines = new int[initSize];
    String[] changes = new String[initSize];
    V2i prevCaretPos = model.getCaretPos();
    int size = 0;
    for (int l = left.line; l <= right.line; l++) {
      CodeLine codeLine = model.document.lines[l];
      if (codeLine.elements.length > 0) {
        String indent = calculateTabIndent(codeLine);
        if (indent == null) continue;
        lines[size] = l;
        changes[size++] = indent;
      }
    }
    lines = Arrays.copyOf(lines, size);
    changes = Arrays.copyOf(changes, size);
    for (int i = 0; i < size; i++) {
      String indent = changes[i];
      int l = lines[i];
      if (l == left.line) left.charPos = Math.max(0, left.charPos - indent.length());
      if (l == right.line) {
        right.charPos = Math.max(0, right.charPos - indent.length());
        setCaretPosWithSelection(model.caretCharPos - indent.length());
      }
    }
    tabDiffHandler(lines, true, changes, prevCaretPos);
  }

  private String calculateTabIndent(CodeLine codeLine) {
    int count = Numbers.clamp(0, tabIndent.length(), codeLine.getBlankStartLength());
    return count == 0 ? null : " ".repeat(count);
  }

  private void tabDiffHandler(
      int[] lines,
      boolean isDelete,
      String[] changes,
      V2i caretPosition
  ) {
    if (lines.length == 0) return;
    int[] from = new int[lines.length];
    Arrays.fill(from, 0);
    model.document.makeTabCpxDiff(lines, from, isDelete, changes, caretPosition);
  }

  boolean handleEnter() {
    if (selection().isAreaSelected()) deleteSelectedArea();
    model.document.lines[model.caretLine].invalidateCache();
    model.document.newLineOp(model.caretLine, model.caretCharPos);
    updateDocumentDiffTimeStamp();
    return setCaretLinePos(model.caretLine + 1, 0, false);
  }

  boolean handleDelete() {
    if (selection().isAreaSelected()) deleteSelectedArea();
    else model.document.deleteChar(model.caretLine, model.caretCharPos);
    adjustEditorScrollToCaret();
    updateDocumentDiffTimeStamp();
    return true;
  }

  boolean handleBackspace() {
    if (selection().isAreaSelected()) {
      deleteSelectedArea();
      return true;
    } else {
      if (model.caretCharPos == 0 && model.caretLine == 0) return true;

      int cLine, cPos;
      if (model.caretCharPos == 0) {
        cLine = model.caretLine - 1;
        cPos = model.document.strLength(cLine);
        model.document.concatLines(cLine);
      } else {
        cLine = model.caretLine;
        cPos = model.caretCharPos - 1;
        model.document.deleteChar(cLine, cPos);
      }
      updateDocumentDiffTimeStamp();
      return setCaretLinePos(cLine, cPos, false);
    }
  }

  public boolean handleInsert(String s) {
    if (editsBlocked()) return false;
    if (selection().isAreaSelected()) deleteSelectedArea();
    String[] lines = SplitText.split(s);

    model.document.insertLines(model.caretLine, model.caretCharPos, lines);

    int newCaretLine = model.caretLine + lines.length - 1;
    int newCaretPos;
    if (newCaretLine == model.caretLine) newCaretPos = model.caretCharPos + lines[0].length();
    else newCaretPos = ArrayOp.last(lines).length();

    setCaretLinePos(newCaretLine, newCaretPos, false);
    setSelectionToCaret();
    updateDocumentDiffTimeStamp();
    return true;
  }

  private void deleteSelectedArea() {
    var leftPos = selection().getLeftPos();
    model.document.deleteSelected(selection());
    setCaretLinePos(leftPos.line, leftPos.charPos, false);
    setSelectionToCaret();
    updateDocumentDiffTimeStamp();
  }

  private void setSelectionToCaret() {
    selection().isSelectionStarted = false;
    selection().startPos.set(model.caretLine, model.caretCharPos);
    selection().endPos.set(model.caretLine, model.caretCharPos);
  }

  private void drawDocumentBottom(int yPosition) {
    if (yPosition < size.y) {
      V2i sizeTmp = context.v2i1;
      int x = pos.x + textBaseX - xOffset;
      sizeTmp.x = mirrored ? vLineX - x
          : textViewWidth + xOffset;
      sizeTmp.y = size.y - yPosition;
      g.drawRect(x, pos.y + yPosition, sizeTmp, colors.editor.bg);
    }
  }

  private void layoutScrollbar() {
    int x = mirrored ? pos.x + scrollBarWidth : pos.x + size.x;
    vScroll.layoutVertical(vScrollPos,
        pos.y,
        editorHeight(), editorVirtualHeight(),
        x, scrollBarWidth);
    hScroll.layoutHorizontal(hScrollPos,
        pos.x + textBaseX,
        textViewWidth, fullWidth,
        pos.y + editorHeight(), scrollBarWidth);
  }

  private void drawScrollBar() {
    boolean vv = vScrollVisible && vScroll.visible();
    boolean hv = hScroll.visible();
    if (vv || hv) {
      g.enableBlend(true);
      if (vv) vScroll.drawBg(g);
      if (hv) hScroll.drawBg(g);
      if (vv) vScroll.drawButton(g);
      if (hv) hScroll.drawButton(g);
    }
  }

  private void drawVerticalLine() {
    vLineSize.y = size.y;
    vLineSize.x = vLineW;
    g.drawRect(vLineX, pos.y, vLineSize, colors.editor.numbersVLine);
    int x2 = mirrored ? pos.x : vLineX + vLineW;
    vLineSize.x = mirrored ? textBaseX - xOffset
        : pos.x + textBaseX - xOffset - x2;
    g.drawRect(x2, pos.y, vLineSize, colors.editor.bg);
//        IdeaCodeColors.ElementsDark.error.v.colorF
  }

  static int clampScrollPos(int pos, int maxScrollPos) {
    return Math.min(Math.max(0, pos), maxScrollPos);
  }

  public void resolveAll() {
    model.resolveAll();
  }

  private Window window() { return context.window; }

  public void openFile(FileHandle f, Runnable onComplete) {
    Debug.consoleInfo("opening file " + f.getName());
    FileHandle.readTextFile(f,
        (source, encoding) -> {
          openFile(source, f.getFullPath(), encoding);
          onComplete.run();
        },
        System.err::println
    );
  }

  public void openFile(String source, String name, String encoding) {
    setCaretLinePos(0, 0, false);
    Model newModel = new Model(source, new Uri(name));
    newModel.setEncoding(encoding);
    setModel(newModel);
  }

  private void onNewModel() {
    externalHighlights = null;
    lineNumbers.setColors(null);
    if (mergeButtons != null)
      mergeButtons.setColors(lineNumbers.colors());
  }

  boolean arrowUpDown(int amount, boolean ctrl, boolean alt, boolean shiftPressed) {
    if (shiftSelection(shiftPressed)) return true;
    if (ctrl && alt) return true;
    if (ctrl) {  //  editorVScrollPos moves, caretLine does not change
      setScrollPosY(vScrollPos + amount * lineHeight * 12 / 10);
    } else if (alt) {
      // todo: smart move to prev/next method start
    } else {
      setCaretLine(model.caretLine + amount, shiftPressed);
      adjustEditorVScrollToCaret();
    }
    return true;
  }

  private boolean moveCaretLeftRight(int shift, boolean ctrl, boolean shiftPressed) {
    if (shiftSelection(shiftPressed)) return true;
    var caretCodeLine = caretCodeLine();
    int newPos = ctrl
            ? shift < 0
                ? caretCodeLine.prevPos(model.caretCharPos)
                : caretCodeLine.nextPos(model.caretCharPos)
            : model.caretCharPos + shift;

    if (newPos > caretCodeLine.totalStrLength) { // goto next line
      if (model.caretLine + 1 < model.document.length()) {
        setCaretLinePos(model.caretLine + 1, 0, shiftPressed);
      }
    } else if (newPos < 0) {  // goto prev line
      if (model.caretLine > 0) {
        int pos = model.document.lines[model.caretLine - 1].totalStrLength;
        setCaretLinePos(model.caretLine - 1, pos, shiftPressed);
      }
    } else {
      setCaretPos(newPos, shiftPressed);
    }
    adjustEditorHScrollToCaret();
    return true;
  }

  private boolean shiftSelection(boolean shift) {
    if (selection().isAreaSelected() && !shift) {
      setSelectionToCaret();
      adjustEditorScrollToCaret();
      return true;
    }
    if (!shift || !selection().isAreaSelected()) setSelectionToCaret();
    return false;
  }

  public boolean setCaretLinePos(int line, int pos, boolean shift) {
    return setCaretLinePos(line, pos, shift, true);
  }

  /**
   * Moves the caret to the given position.
   *
   * @param adjustScroll false to leave the viewport where it is, for callers
   *                     that do their own reveal
   */
  private boolean setCaretLinePos(int line, int pos, boolean shift, boolean adjustScroll) {
    model.caretCharPos = pos;
    return setCaretLine(line, shift, adjustScroll);
  }

  private boolean setCaretLine(int value, boolean shift) {
    return setCaretLine(value, shift, true);
  }

  private boolean setCaretLine(int value, boolean shift, boolean adjustScroll) {
    model.caretLine = Numbers.clamp(0, value, model.document.length() - 1);
    // caretLine = -1;
    return setCaretPos(model.caretCharPos, shift, adjustScroll);
  }

  private boolean setCaretPos(int charPos, boolean shift) {
    return setCaretPos(charPos, shift, true);
  }

  private boolean setCaretPos(int charPos, boolean shift, boolean adjustScroll) {
    model.caretCharPos = Numbers.clamp(0, charPos, caretCodeLine().totalStrLength);
    recomputeCaretPosY();
    if (adjustScroll) adjustEditorScrollToCaret();
    if (shift) selection().isSelectionStarted = true;
    selection().select(model.caretLine, model.caretCharPos);
    selection().isSelectionStarted = false;
    notifyCaretLine();
    return true;
  }

  void setCaretPosWithSelection(int charPos) {
    Selection prevSelection = new Selection(selection());
    setCaretPos(charPos, false);
    selection().set(prevSelection);
  }

  private void adjustEditorScrollToCaret() {
    adjustEditorVScrollToCaret();
    adjustEditorHScrollToCaret();
  }

  private void adjustEditorVScrollToCaret() {
    int editVisibleYMin = vScrollPos;
    int editVisibleYMax = vScrollPos + editorHeight();
    int line = docToView.docToView(model.caretLine);
    // caret line is not visible
    if (line < 0)
      return;

    int caretVisibleY0 = line * lineHeight;
    int caretVisibleY1 = line * lineHeight + lineHeight;

    if (caretVisibleY0 < editVisibleYMin + lineHeight) {
      setScrollPosY(caretVisibleY0 - lineHeight);
    } else if (caretVisibleY1 > editVisibleYMax - lineHeight) {
      setScrollPosY(caretVisibleY1 - editorHeight() + lineHeight);
    }
  }

  /**
   * Clamp horizontal scroll after the text column changes width.
   *
   * Widening only needs the clamp: {@code hScrollPos} can sit past the new
   * maximum, and a view scrolled away from the caret must stay there.
   * Narrowing reveals the caret only when that shrink is what pushed it
   * out of the viewport.
   */
  private void adjustHScrollAfterTextWidthChange(int oldTextWidth) {
    int oldScroll = hScrollPos;
    setScrollPosX(hScrollPos);
    if (textViewWidth >= oldTextWidth) return;
    if (caretInHorizontalViewport(oldScroll, oldTextWidth)
        && !caretInHorizontalViewport(hScrollPos, textViewWidth))
      adjustEditorHScrollToCaret();
  }

  private boolean caretInHorizontalViewport(int scroll, int textWidth) {
    return caretPosX >= scroll && caretPosX < scroll + textWidth;
  }

  private void adjustEditorHScrollToCaret() {
    int xOffset = Numbers.iRnd(context.dpr * EditorConst.CARET_X_OFFSET);

    int editVisibleXMin = hScrollPos;
    int editVisibleXMax = hScrollPos + textViewWidth;
    int caretVisibleX0 = caretPosX;
    int caretVisibleX1 = caretPosX + xOffset;

    if (caretVisibleX0 < editVisibleXMin + xOffset) {
      setScrollPosX(caretVisibleX0 - xOffset);
    } else if (caretVisibleX1 > editVisibleXMax - xOffset) {
      setScrollPosX(caretVisibleX1 - textViewWidth + xOffset);
    }
  }

  private void applyHighlights() {
    clearUsages();
    externalHighlights.buildUsages(model.document, model.usages);
  }

  public void findUsages(V2i position, ReferenceProvider.Provider provider) {
    Pos pos = computeCharPos(position);
    if (pos == null) return;
    if (model.document.toSourcePos(pos) == null) return;

    if (provider != null) {
      // todo: probable bug: position captured is used to computeCharPos in showUsagesViaLocations,
      // but the result may differ from previous (local) "Pos pos" value
      provider.provideReferences(model, pos.line, pos.charPos, true,
          (locs) -> showUsagesViaLocations(position, locs), onError);
    }
  }

  public void findUsages(V2i position, DefDeclProvider.Provider provider) {
    Pos pos = computeCharPos(position);
    if (pos == null) return;
    if (model.document.toSourcePos(pos) == null) return;
    Pos startPos = model.document.getElementStart(pos.line, pos.charPos);
    String elementName = getElementNameByStartPos(startPos);

    if (provider != null) {
      provider.provide(model, pos.line, pos.charPos,
          (locs) -> gotoDefinition(position, locs, elementName), onError);
      return;
    }

    Pos sourceStart = model.document.toSourcePos(startPos);
    if (sourceStart == null) {
      ui.displayNoUsagesPopup(position);
      return;
    }

    Pos def = model.document.usageToDef.get(sourceStart);
    if (def != null) {
      Pos defDoc = model.document.toDocPos(def);
      if (defDoc != null) gotoUsage(defDoc);
      return;
    }

    List<Pos> usages = model.document.defToUsages.get(sourceStart);
    if (usages == null || usages.isEmpty()) {
      ui.displayNoUsagesPopup(position);
    } else {
      ui.showUsagesWindow(position, mapUsagesToDoc(usages), this, elementName);
    }
  }

  private void showUsagesViaLocations(V2i position, Location[] locs) {
    if (locs.length == 0) {
      ui.displayNoUsagesPopup(position);
    } else {
      Pos charPos = computeCharPos(position);
      if (charPos != null) {
        Pos startPos = model.document.getElementStart(charPos.line, charPos.charPos);
        ui.showUsagesWindow(position, locs, this, getElementNameByStartPos(startPos));
      }
    }
  }

  public final void gotoUsage(Pos defPos) {
    setCaretLinePos(defPos.line, defPos.charPos, false);
    int nextPos = caretCodeLine().nextPos(model.caretCharPos);
    selection().endPos.set(model.caretLine, nextPos);
    selection().startPos.set(model.caretLine, model.caretCharPos);
    model.computeUsages();
  }

  public void useDocumentHighlightProvider(int line, int column) {
    var p = registrations.findDocumentHighlightProvider(model.language(), model.uriScheme());
    if (p != null) {
      Model saveModel = model;
      p.provide(model, line, column,
          highlights -> setHighlights(saveModel, line, column, highlights),
          onError);
    }
  }

  void setHighlights(Model saveModel, int line, int column, DocumentHighlight[] highlights) {
    if (model != saveModel || model.caretLine != line || model.caretCharPos != column) return; // late reply
    externalHighlights = new ExternalHighlights(line, column, highlights);
    applyHighlights();
  }

  Pos computeCharPos(V2i eventPosition) {
    int vLine = mouseToVLineClamped(eventPosition.y);
    int line = docToView.viewToDoc(vLine);
    return line < 0 ? null : computeCharPos(eventPosition, line);
  }

  Pos computeCharPos(V2i eventPosition, int line) {
    int localX = eventPosition.x - pos.x - textBaseX + hScrollPos;
    int documentXPosition = Math.max(0, localX);
    int charPos = model.document.lines[line].computeCharPos(documentXPosition, g.mCanvas, fonts);
    return new Pos(line, charPos);
  }

  private int mouseToVLine(int mouseY) {
    int localY = mouseY - pos.y + vScrollPos;
    return localY / lineHeight;
  }

  private int mouseToVLineClamped(int mouseY) {
    return Numbers.clamp(0,
        mouseToVLine(mouseY), getNumLines() - 1);
  }

  private void textSelectMouseDrag(MouseEvent event) {
    Pos pos = computeCharPos(event.position);
    if (pos != null) {
      moveCaret(pos);
      selection().select(model.caretLine, model.caretCharPos);
      adjustEditorScrollToCaret();
    }
  }

  private void moveCaret(Pos pos) {
    model.caretLine = pos.line;
    model.caretCharPos = pos.charPos;
    recomputeCaretPosY();
    notifyCaretLine();
  }

  private void recomputeCaretPosY() {
    caretPosX = dpr == 0 ? 0 :
        caretCodeLine().computePixelLocation(
            model.caretCharPos, g.mCanvas, fonts);
    startBlinking();
  }

  private boolean gotoByLocalProvider(V2i position, Pos elementStart, String elementName) {
    Pos sourceStart = model.document.toSourcePos(elementStart);
    if (sourceStart == null) return false;
    var defPos = model.document.usageToDef.get(sourceStart);
    if (defPos != null) {
      Pos defDoc = model.document.toDocPos(defPos);
      if (defDoc != null) gotoUsage(defDoc);
      return defDoc != null;
    } else {
      var usagesList = model.document.defToUsages.get(sourceStart);
      if (usagesList != null && !usagesList.isEmpty()) {
        List<Pos> docUsages = mapUsagesToDoc(usagesList);
        if (docUsages.isEmpty()) return false;
        if (docUsages.size() == 1) {
          gotoUsage(docUsages.get(0));
          return true;
        } else {
          ui.showUsagesWindow(position, docUsages, this, elementName);
          return true;
        }
      }
    }
    return false;
  }

  private List<Pos> mapUsagesToDoc(List<Pos> sourceUsages) {
    List<Pos> docUsages = new ArrayList<>(sourceUsages.size());
    for (Pos usage : sourceUsages) {
      Pos doc = model.document.toDocPos(usage);
      if (doc != null) docUsages.add(doc);
    }
    return docUsages;
  }

  private void gotoDefinition(V2i position, Location[] locs, String elementName) {
    switch (locs.length) {
      case 0 -> ui.displayNoUsagesPopup(position);
      case 1 -> gotoDefinition(locs[0]);
      default -> ui.showUsagesWindow(position, locs, this, elementName);
    }
  }

  public void gotoDefinition(Location loc) {
    if (!Objects.equals(loc.uri, model.uri)) {
      EditorOpener editorOpener = registrations.findOpener();
      if (editorOpener != null) {
        window().runLater(() -> {
          editorOpener.open(loc.uri, loc.range, null);
        });
      }
    } else {
      updateSelectionViaRange(loc.range);
    }
  }

  private void updateSelectionViaRange(Range range) {
    setCaretLinePos(range.startLineNumber, range.startColumn, false);
    selection().startPos.set(range.startLineNumber, range.startColumn);
    selection().endPos.set(range.endLineNumber, range.endColumn);
  }

  void onClickText(MouseEvent event) {
    if (!event.ctrl) return;

    V2i eventPosition = event.position;
    Pos pos = computeCharPos(eventPosition);
    if (pos == null) return;
    if (model.document.toSourcePos(pos) == null) return;
    Pos startPos = model.document.getElementStart(pos.line, pos.charPos);
    String elementName = getElementNameByStartPos(startPos);

    var provider = registrations.findDefinitionProvider(model.language(), model.uriScheme());
    if (provider != null) {
      provider.provide(model, pos.line, pos.charPos,
          (locs) -> gotoDefinition(eventPosition, locs, elementName), onError);
    } else {
      // Default def provider
      if (gotoByLocalProvider(eventPosition, startPos, elementName)) return;
    }
  }

  void onDoubleClickText(V2i eventPosition) {
    Pos pos = computeCharPos(eventPosition);
    if (pos == null) return;
    CodeLine line = codeLine(pos.line);
    int wordStart = line.getElementStart(model.caretCharPos);
    int wordEnd = line.nextPos(model.caretCharPos);
    CodeElement elem = line.getCodeElement(wordStart);

    // Select line without tale if double-clicking the end of the line
    if (wordEnd - 1 == line.totalStrLength) {
      selection().startPos.set(model.caretLine, line.getBlankStartLength());
      selection().endPos.set(model.caretLine, line.totalStrLength);
      return;
    }

    // Select adjacent CodeElements if one ' ', or the whole line
    if (elem != null && elem.s.isBlank()) {
      if (wordStart == model.caretCharPos) {
        wordStart = line.getElementStart(wordStart - 1);
        wordEnd = line.nextPos(wordStart);
      } else if (wordEnd == model.caretCharPos) {
        wordStart = line.getElementStart(wordEnd + 1);
        wordEnd = line.nextPos(wordStart);
      } else {
        selection().selectLine(model.caretLine);
        return;
      }
    }

    // Select CodeElement that holds the caret inside
    selection().startPos.set(model.caretLine, wordStart);
    selection().isSelectionStarted = true;
    setCaretLinePos(model.caretLine, wordEnd, false);
    selection().isSelectionStarted = false;
    saveToNavStack();
  }

  void onTripleClickText() {
    selection().selectLine(model.caretLine);
    model.navStack.pop();
    saveToNavStack();
  }

  CodeLine caretCodeLine() {
    return model.caretCodeLine();
  }

  CodeLine codeLine(int n) {
    return model.document.lines[n];
  }

  // InputListener methods

  Consumer<ScrollBar.Event> vScrollHandler =
      event -> setScrollPosY(event.getPosition(maxVScrollPos()));

  Consumer<ScrollBar.Event> hScrollHandler =
      event -> setScrollPosX(event.getPosition(maxHScrollPos()));


  @Override
  public boolean onScroll(MouseEvent event, float dX, float dY) {
    // chrome sends 150px, firefox send "6 lines"
    int changeY = Numbers.iRnd(lineHeight * 4 * dY / 150);
    int changeX = Numbers.iRnd(dX);
    if (changeY != 0) setScrollPosY(vScrollPos + changeY);
    if (changeX != 0) setScrollPosX(hScrollPos + changeX);
    return true;
  }

  public boolean onMouseUp(MouseEvent event, int button) {
    if (mergeButtons != null && mergeButtons.onMouseUp(event, button))
      return true;
    selection().isSelectionStarted = false;

    if (isInsideText(event.position)) {
      int line = docToView.viewToDoc(mouseToVLine(event.position.y));
      if (line < CodeLineMapping.outOfRange) {
        int runnable = CodeLineMapping.regionIndex(line);
        if (runnable == hoveredCollapsedRegion && compactModeActions != null)
          compactModeActions.accept(runnable);
      }
    }
    return true;
  }

  public Consumer<MouseEvent> onMouseDown(MouseEvent event, int button) {
    if (!context.isFocused(this))
      context.setFocus(this);
    lastMouseDownPos.set(event.position);

    if (button == MOUSE_BUTTON_LEFT) {
      if (mergeButtons != null) {
        var lock = mergeButtons.onMouseDown(event, button, context.windowCursor);
        if (lock != null) return lock;
      }

      V2i mousePos = event.position;
      int codeMapLine = hitTestFindDiff(mousePos);

      // when clicked to a change on codeMap -> forward to vScroll only if hit button
      if (vScrollVisible && (codeMapLine < 0 || vScroll.hitButton(mousePos))) {
        var lock = vScroll.onMouseDown(mousePos, vScrollHandler, true);
        if (lock != null) return lock;
      }

      // when clicked to a change on codeMap -> forward to hScroll only if hit button
      if (codeMapLine < 0 || hScroll.hitButton(mousePos)) {
        var lock = hScroll.onMouseDown(mousePos, hScrollHandler, false);
        if (lock != null) return lock;
      }

      if (codeMapLine >= 0) {
        revealLineInCenter(codeMapLine);
        return MouseListener.Static.emptyConsumer;
      }

      if (lineNumbers.hitTest(mousePos))
        return MouseListener.Static.emptyConsumer;

      if (isInsideText(event.position)) {
        int line = docToView.viewToDoc(mouseToVLine(event.position.y));
        // hit compacted region
        if (line < CodeLineMapping.outOfRange) {
          return this::onMouseMove;
        } else {
          saveToNavStack();
          Pos pos = computeCharPos(mousePos);
          if (pos == null)
            return MouseListener.Static.emptyConsumer;
          moveCaret(pos);
          model.computeUsages();

          if (!event.shift && !selection().isSelectionStarted) {
            selection().startPos.set(model.caretLine, model.caretCharPos);
          }

          selection().isSelectionStarted = true;
          selection().select(model.caretLine, model.caretCharPos);
          return this::textSelectMouseDrag;
        }
      }
    }
    return MouseListener.Static.emptyConsumer;
  }

  private boolean hitMergeButtons(V2i pos) {
    return mergeButtons != null && mergeButtons.hitTest(pos);
  }

  public boolean onMouseClick(MouseEvent event, int button, int clickCount) {
    if (button == MOUSE_BUTTON_LEFT) {
      if (lineNumbers.hitTest(event.position)) {
        if (syncPoints != null && syncPoints.hasAnotherPoint()) {
          int line = computeSyncPoint(event.position);
          syncPoints.setPoint(line);
        }
        return true;
      }
      if (hitMergeButtons(event.position))
        return true;
      switch (clickCount) {
        case 1 -> onClickText(event);
        case 2 -> onDoubleClickText(event.position);
        case 3 -> onTripleClickText();
      }
    }
    return true;
  }

  @Override
  public boolean onMouseMove(MouseEvent event) {
    onMouseMove(event, context.windowCursor);
    return false;
  }

  @Override
  protected void onMouseLeaveWindow() {
    if (mergeButtons != null)
      mergeButtons.onMouseLeave();
//     lineNumbers.onMouseLeave();
  }

  private int hitTestFindDiff(V2i mousePos) {
    return !codeMapShown() || codeMap == null
        || codeMapViewToDoc == null ? -1 :
        DiffImage.findDiff(
            mousePos, codeMapX(), codeMapY(), codeMapSize,
            codeMapViewToDoc, model.diffModel);
  }

  boolean onMouseMoveCodeMap(V2i mousePos, SetCursor setCursor) {
    return hitTestFindDiff(mousePos) >= 0 && setCursor.set(Cursor.pointer);
  }

  public void onMouseMove(MouseEvent event, SetCursor setCursor) {
    V2i mousePos = event.position;
    if (syncPoints != null)
      syncPoints.clearHoverSyncPoint();
    hoveredCollapsedRegion = -1;
    var codeMap = onMouseMoveCodeMap(mousePos, setCursor);
    var scroll = !codeMap && (
        (vScrollVisible && vScroll.onMouseMove(mousePos, setCursor)) |
            hScroll.onMouseMove(mousePos, setCursor));

    if (scroll || codeMap) {
      onMouseLeaveWindow();
    } else {
      var mb = mergeButtons != null && mergeButtons.onMouseMove(event, setCursor);
      var ln = lineNumbers.hitTest(event.position);
      if (ln) {
        if (syncPoints != null && syncPoints.hasAnotherPoint()) {
          syncPoints.setHoverSyncPoint(computeSyncPoint(event.position));
          if (!mb) setCursor.set(Cursor.pointer);
        } else if (!mb) {
          setCursor.setDefault();
        }
      }
      mb |= ln;
      if (!mb && hitTest(mousePos)) {
        if (isInsideText(mousePos)) {
          int line = docToView.viewToDoc(mouseToVLine(mousePos.y));
          if (event.ctrl) {
            if (line >= 0) {
              Pos pos = computeCharPos(mousePos, line);
              model.document.moveToElementStart(pos);
              boolean hasUsage = model.document.hasDefOrUsagesForElementPos(pos);
              setCursor.set(hasUsage ? Cursor.pointer : Cursor.text);
            }
          } else {
            if (line < CodeLineMapping.outOfRange) {
              hoveredCollapsedRegion = CodeLineMapping.regionIndex(line);
              setCursor.set(Cursor.pointer);
            } else {
              setCursor.set(Cursor.text);
            }
          }
        } else {
          setCursor.setDefault();
        }
      }
    }
  }

  public void onKey(InputListeners.KeyHandler onKey) {
    this.onKey = onKey;
  }

  public boolean onKeyPress(KeyEvent event) {
//    Debug.consoleInfo("EditorComponent::onKey: " + event.toString());
    if (onKey != null) {
      if (onKey.onKeyPress(event)) return true;
      if (event.prevented) return false;
    }

    if (KeyCode.isFKey(event.keyCode) ||
        event.keyCode == KeyCode.ESC ||
        event.keyCode == KeyCode.ContextMenu)
      return false;

    if (event.ctrl && event.keyCode == KeyCode.A) return selectAll();

    if (!editsBlocked() && event.ctrl && event.keyCode == KeyCode.Z) {
      undoLastDiff(event.shift);
      return true;
    }

    if (handleDoubleKey(event)) return true;
    if (handleDebug(event)) return true;
    if (handleSpecialKeys(event)) return true;
    if (handleNavigation(event)) return true;
    if (handleEditingKeys(event)) return true;

    if (event.ctrl && event.keyCode == KeyCode.W) {
      Debug.consoleInfo("Ctrl-W is not possible ;)");
      return true;
    }

    if (event.ctrl || event.alt || event.meta) return false;
    return event.key.length() > 0 && handleInsert(event.key);
  }

  void debugPrintDocumentIntervals() {
    model.document.printIntervals();
  }

  void parseViewport() {
    int first = getFirstLine();
    int last = getLastLine();
    if (enableDiffAligning) {
      int firstDoc = -1, lastDoc = -1;
      for (int i = first; i <= last; i++) {
        int doc = docToView.viewToDoc(i);
        if (doc >= 0) {
          if (firstDoc < 0) firstDoc = doc;
          lastDoc = doc;
        }
      }
      if (firstDoc < 0) return;
      first = firstDoc;
      last = lastDoc;
    }
    model.parseViewport(first, last);
  }

  public void parseFullFile() {
    model.parseFullFile();
  }

  public void iterativeParsing() {
    model.iterativeParsing();
  }

  public boolean onCopy(Consumer<String> setText, boolean isCut) {
    if (isCut && editsBlocked()) return false;
    var left = selection().getLeftPos();
    int line = left.line;
    String result;

    if (!selection().isAreaSelected()) {
      result = model.document.copyLine(line);
      int newLine = Math.min(model.document.length() - 1, line);

      selection().endPos.set(newLine, 0);
      if (line < model.document.length() - 1)
        selection().startPos.set(newLine + 1, 0);
      else
        selection().endPos.set(newLine, model.document.strLength(newLine));

      if (isCut) deleteSelectedArea();
      else setCaretLinePos(line, 0, false);
    } else {
      result = model.document.copy(selection(), isCut);
      if (isCut) {
        setCaretLinePos(left.line, left.charPos, false);
        setSelectionToCaret();
        updateDocumentDiffTimeStamp();
      }
    }

    setText.accept(result);
    return true;
  }

  @Override
  public Consumer<String> onPaste() {
    return this::handleInsert;
  }

  private boolean isInsideText(V2i position) {
    return Rect.isInside(position,
        pos.x + textBaseX - xOffset, pos.y,
        textViewWidth + xOffset, editorHeight());
  }

  private boolean handleSpecialKeys(KeyEvent event) {
//    if (KeyCode.F1 <= event.keyCode && event.keyCode <= KeyCode.F12) return true;
    return switch (event.keyCode) {
      case KeyCode.INSERT, KeyCode.Pause, KeyCode.META,
          KeyCode.CapsLock, KeyCode.NumLock, KeyCode.ScrollLock,
          KeyCode.ALT, KeyCode.SHIFT, KeyCode.CTRL -> true;
      default -> false;
    };
  }

  private boolean handleEditingKeys(KeyEvent event) {
    if (editsBlocked()) return false;
    return switch (event.keyCode) {
      case KeyCode.TAB -> handleTab(event.shift);
      case KeyCode.ENTER -> handleEnter();
      case KeyCode.DELETE -> handleDelete();
      case KeyCode.BACKSPACE -> handleBackspace();
      default -> false;
    };
  }

  private boolean handleNavigation(KeyEvent event) {
    boolean result = switch (event.keyCode) {
      case KeyCode.ARROW_UP ->
          arrowUpDown(-1, event.ctrl, event.alt, event.shift);
      case KeyCode.ARROW_DOWN ->
          arrowUpDown(1, event.ctrl, event.alt, event.shift);
      case KeyCode.PAGE_UP -> pgUp(event);
      case KeyCode.PAGE_DOWN -> pgDown(event);
      case KeyCode.ARROW_LEFT ->
          event.ctrl && event.alt ? navigateBack() :
              moveCaretLeftRight(-1, event.ctrl, event.shift);
      case KeyCode.ARROW_RIGHT ->
          event.ctrl && event.alt ? navigateForward() :
              moveCaretLeftRight(1, event.ctrl, event.shift);
      case KeyCode.HOME ->
          shiftSelection(event.shift)
              || setCaretPos(0, event.shift);
      case KeyCode.END -> shiftSelection(event.shift) ||
          setCaretPos(caretCodeLine().totalStrLength, event.shift);
      default -> false;
    };
    if (result && event.shift)
      selection().endPos.set(model.caretLine, model.caretCharPos);
    if (result) model.computeUsages();
    return result;
  }

  void saveToNavStack() {
    NavigationContext curr = model.navStack.getCurrentCtx();
    if (curr != null && model.caretLine == curr.getLine() && model.caretCharPos == curr.getCharPos()) {
      return;
    }
    model.navStack.add(new NavigationContext(
        model.caretLine,
        model.caretCharPos,
        selection()
    ));
  }

  boolean navigateBack() {
    saveToNavStack();
    NavigationContext prev = model.navStack.getPrevCtx();
    if (prev == null) return true;
    setCaretLinePos(prev.getLine(), prev.getCharPos(), false);
    selection().set(prev.getSelection());
    return true;
  }

  boolean navigateForward() {
    NavigationContext curr = model.navStack.getNextCtx();
    if (curr == null) return true;
    setCaretLinePos(curr.getLine(), curr.getCharPos(), false);
    selection().set(curr.getSelection());
    return true;
  }

  boolean pgDown(KeyEvent event) {
    return event.ctrl
        ? setCaretLine((vScrollPos + editorHeight()) / lineHeight - 1, event.shift)
        : arrowUpDown(Numbers.iDivRound(editorHeight(), lineHeight) - 2,
        false, event.alt, event.shift);
  }

  boolean pgUp(KeyEvent event) {
    return event.ctrl
        ? setCaretLine(Numbers.iDivRoundUp(vScrollPos, lineHeight), event.shift)
        : arrowUpDown(2 - Numbers.iDivRound(editorHeight(), lineHeight),
        false, event.alt, event.shift);
  }

  private boolean handleDebug(KeyEvent event) {
    if (event.alt || event.ctrl) {
      if (event.keyCode >= KeyCode._0 && event.keyCode <= KeyCode._9) {
        int index = event.keyCode - KeyCode._0;
        Runnable r = debugFlags[index];
        if (r != null) r.run();
        return true;
      }
    }
    return false;
  }

  private boolean handleDoubleKey(KeyEvent event) {
    if (event.ctrl || event.alt) return false;
    if (event.key.equals("{")) {
      handleInsert("{}");
      setCaretPos(model.caretCharPos - 1, false);
      return true;
    }
    if (event.key.equals("(")) {
      handleInsert("()");
      setCaretPos(model.caretCharPos - 1, false);
      return true;
    }
    if (event.key.equals("[")) {
      handleInsert("[]");
      setCaretPos(model.caretCharPos - 1, false);
      return true;
    }
    if (event.key.equals("<")) {
      handleInsert("<>");
      setCaretPos(model.caretCharPos - 1, false);
      return true;
    }
    if (event.key.equals("\"")) {
      handleInsert("\"\"");
      setCaretPos(model.caretCharPos - 1, false);
      return true;
    }
    if (event.key.equals("'")) {
      handleInsert("''");
      setCaretPos(model.caretCharPos - 1, false);
      return true;
    }
    return false;
  }

  public boolean selectAll() {
    int line = model.document.length() - 1;
    int charInd = model.document.strLength(line);
    selection().startPos.set(0, 0);
    selection().endPos.set(model.document.length() - 1, charInd);
    return true;
  }

  private void updateDocumentDiffTimeStamp() {
    model.document.setLastDiffTimestamp(window().timeNow());
  }

  public void setPosition(int column, int lineNumber) {
    setCaretLinePos(lineNumber, column, false);
  }

  public int caretLine() { return model.caretLine; }
  public int caretCharPos() { return model.caretCharPos; }

  public void setSelection(
      int endColumn,
      int endLineNumber,
      int startColumn,
      int startLineNumber
  ) {
    selection().getLeftPos().set(startLineNumber,startColumn);
    selection().getRightPos().set(endLineNumber, endColumn);
  }

  public EditorRegistrations registrations() { return registrations; }

  public void setModel(Model model) {
    // todo: remove model.clearUsages() from  onNewModel
    onNewModel();

    // codeMapShown() follows the model. Capture it before the swap: a model
    // that already has a diff must inset the text, and dropping a diff must
    // give that width back. setCodeMapVisible(true) cannot repair the first
    // case, because the flag is already true and the method returns.
    boolean hadMap = codeMapShown();
    Model oldModel = this.model;
    this.model = model;
    clearCompactViewModel();
    oldModel.removeGetUndoBuffer(getUndoBuffer);
    oldModel.detachEditor(this);
    model.addGetUndoBuffer(getUndoBuffer);
    model.attachEditor(this, window().worker());
    if (model.document.isMapped()) {
      readonly = true;
    }
    vScrollPos = Numbers.iRnd(model.vScrollLine * lineHeight);
    lastNotifiedCaretLine = -1;
    notifyCaretLine();
    notifyVScrollObserver();
    // A digit-count change lays the editor out, and that layout already
    // uses the new model, so the map inset is included. Laying out again
    // would make the scroll adjustment treat the line-number gutter as
    // part of the strip.
    int digitsBefore = numDigits;
    checkLineNumbersLayout();
    if (dpr != 0 && (hadMap != codeMapShown()
        || (codeMapShown() && codeMap == null))) {
      if (digitsBefore == numDigits) internalLayout();
      // caretPosX still belongs to the previous model until this runs.
      // The narrowing path reads it to decide whether the strip covered
      // the caret, so it must be the new model's caret first.
      recomputeCaretPosY();
      adjustHScrollAfterTextWidthChange(textViewWidth
          + codeMapTextInset(codeMapShown())
          - codeMapTextInset(hadMap));
    }
    if (model.hasDiffModel()) {
      if (size.y > 0) buildDiffMap();
    } else {
      clearCodeMap();
    }
  }

  private boolean editsBlocked() {
    if (model.document.isMapped()) {
      if (!readonly) model.document.warnMappedReadonly();
      return true;
    }
    return readonly;
  }

  private void clearUsages() {
    model.clearUsages();
  }

  public Model model() { return model; }

  public void setLanguage(String language) {
    model.setLanguage(language);
    model.parseFullFile();
  }

  public int computeSyncPoint(V2i eventPosition) {
    int localY = eventPosition.y - pos.y;
    int viewDocLength = docToView.docToViewCursor(model.document.length() - 1) + 1;
    int viewLine = Numbers.clamp(0, (localY + vScrollPos) / lineHeight, viewDocLength);
    if (viewLine == viewDocLength) return model.document.length();
    int docLine = docToView.viewToDoc(viewLine);
    if (docLine < CodeLineMapping.outOfRange && docToView instanceof CompactCodeMapping mapping) {
      docLine = mapping.data[CompactCodeMapping.regionIndex(docLine)].startLine;
    }
    return docLine;
  }

  public int[] syncPoints() {
    return syncPoints.syncPoints();
  }

  public int[] copiedSyncPoints() {
    return syncPoints.copiedSyncPoints();
  }

  public boolean hasSyncPoints() {
    return syncPoints != null && syncPoints.hasSyncPoints();
  }

  public boolean hasSyncPoint(V2i eventPos) {
    int lineInd = computeSyncPoint(eventPos);
    return hasSyncPoint(lineInd);
  }

  private boolean hasSyncPoint(int syncPoint) {
    return syncPoints != null && syncPoints.hasPoint(syncPoint);
  }

  public void toggleSyncPoint(V2i eventPos) {
    if (syncPoints == null) return;
    int lineInd = computeSyncPoint(eventPos);
    if (syncPoints.hasPoint(lineInd))
      syncPoints.removeSyncPoint(lineInd);
    else
      syncPoints.setPoint(lineInd);
  }

  public void revealLineInCenter(int lineNumber) {
    revealLineInCenter(lineNumber, true);
  }

  private void revealLineInCenter(int lineNumber, boolean notifyObserver) {
    int viewLine = docToView.docToViewCursor(lineNumber);
    if (viewLine < 0) return;
    int computed = lineHeight *
        (viewLine - (editorHeight() / (lineHeight * 2)) - 1);
    setScrollPosY(computed, notifyObserver);
  }

  public void revealLine(int lineNumber) {
    revealLine(lineNumber, true);
  }

  public void highlightRanges(Range[] ranges) {
    model.highlightRanges = ranges;
    window().repaint();
  }

  /**
   * Selects the next highlighted range after the caret and reveals it in the
   * center. Scrolls to center the match and notifies the vertical scroll
   * observer only when the clamped position changes (same as
   * {@code selectAndReveal(range, true, true)}). No-op when there is no next
   * range.
   */
  public void selectNextRange() {
    Range range = model.findAdjacentHighlightRange(true);
    if (range == null) return;
    selectAndReveal(range, true, true);
    window().repaint();
  }

  /**
   * Selects the previous highlighted range before the caret and reveals it in
   * the center. Scrolls to center the match and notifies the vertical scroll
   * observer only when the clamped position changes (same as
   * {@code selectAndReveal(range, true, true)}). No-op when there is no
   * previous range. A caret inside a match skips that match and goes to the
   * one before it.
   */
  public void selectPrevRange() {
    Range range = model.findAdjacentHighlightRange(false);
    if (range == null) return;
    selectAndReveal(range, true, true);
    window().repaint();
  }

  private void revealLine(int lineNumber, boolean notifyObserver) {
    int viewLine = docToView.docToViewCursor(lineNumber);
    if (viewLine < 0) return;
    // docToViewCursor is 0-based, the same coordinate caret layout uses
    // (viewLine * lineHeight). The line counts as revealed only when it is
    // fully inside the viewport; a top that merely intersects the viewport
    // still leaves the rest of the line clipped.
    int lineTop = viewLine * lineHeight;
    if (lineTop >= vScrollPos) {
      if (lineTop + lineHeight <= vScrollPos + editorHeight()) return;
      setScrollPosY(viewLine > getNumLines()
          ? maxVScrollPos()
          : (viewLine + 1) * lineHeight - editorHeight(), notifyObserver);
    } else {
      setScrollPosY((viewLine - 2) * lineHeight, notifyObserver);
    }
  }

  /**
   * Selects the given document range, optionally scrolling it into view.
   *
   * <p>The caret is placed at the range start.
   *
   * <p>When {@code shouldReveal} is false, nothing is scrolled: only the
   * selection and the caret move. When it is true, the range start is revealed
   * on both axes. Vertical scrolling follows {@link #revealLineInCenter};
   * horizontal scrolling follows the caret, which this call places at the
   * range start.
   *
   * <p>The reveal notifies the vertical scroll observer only when
   * {@code fireVScrollListener} is true and the vertical position changed. The
   * diff sync listener is not suppressed. Horizontal scrolling notifies the
   * diff horizontal-scroll listener, same as a caret move.
   *
   * @param range               range in document coordinates, 0-based
   * @param shouldReveal        true to scroll the range start into view
   *                            vertically and horizontally, false to only
   *                            select
   * @param fireVScrollListener whether to notify the vertical scroll observer
   *                            after the call
   */
  public void selectAndReveal(Range range, boolean shouldReveal, boolean fireVScrollListener) {
    setCaretLinePos(range.startLineNumber, range.startColumn, false, false);
    selection().startPos.set(range.startLineNumber, range.startColumn);
    selection().endPos.set(range.endLineNumber, range.endColumn);
    if (shouldReveal) {
      revealLineInCenter(range.startLineNumber, fireVScrollListener);
      // revealLineInCenter only moves the vertical scroll. The caret is already
      // at the range start, so the same horizontal adjustment a caret move uses
      // brings that column into view.
      adjustEditorHScrollToCaret();
    }
  }

  public char[] getChars() {
    return model.document.getChars();
  }

  private String getElementNameByStartPos(Pos startPos) {
    CodeElement codeElement = model.document.getCodeElement(startPos);
    if (codeElement != null) return codeElement.s;
    return "";
  }


  public void setDiffModel(LineDiff[] lineDiffs) {
    if (debugDiffModel) {
      int docLength = model.document.length();
      int diffLength = lineDiffs == null ? 0 : lineDiffs.length;
      boolean diffInLength = docLength != diffLength;
      System.out.println("EditorComponent.setDiffModel: docL=" + docLength
          + ", lineDiffs.length = " + diffLength
          + (diffInLength ? " docLength != diffLength" : ""));
    }
    boolean hadMap = codeMapShown();
    int oldTextWidth = textViewWidth;
    model.diffModel = lineDiffs;
    // todo: we can improve this by adding shareble
    // diff map between LineNumberComponent and codeMapTexture
    updateLineNumbersColors();
    if (hadMap != codeMapShown() && dpr != 0) {
      internalLayout();
      adjustHScrollAfterTextWidthChange(oldTextWidth);
    }
    if (LineDiff.notEmpty(lineDiffs)) {
      if (size.y > 0)
        buildDiffMap();
    } else {
      clearCodeMap();
      if (enableDiffAligning) clearCompactViewModel();
    }
  }

  public void setDiffRanges(DiffRange[] ranges, boolean left) {
    if (!enableDiffAligning) return;
    if (ranges == null || ranges.length == 0) {
      clearCompactViewModel();
      return;
    }
    setCompactViewModel(new AlignedDiffMapping(ranges, left), null);
  }

  public void updateLineNumbersColors() {
    if (model.hasDiffModel()) {
      var colors = LineDiff.colors(model.diffModel);
      lineNumbers.setColors(colors);
      if (mergeButtons != null) mergeButtons.setColors(colors);
    } else {
      lineNumbers.setColors(null);
      if (mergeButtons != null) mergeButtons.setColors(lineNumbers.colors());
    }
  }

  public void highlightResolveError(boolean highlight) {
    model.highlightResolveError = highlight;
  }

  public Selection selection() {
    return model.selection;
  }

  public void fireFileLexed() {
    if (fullFileLexedListener != null) {
      fullFileLexedListener.accept(this);
    }
    window().repaint();
  }

  @Override
  public void fireFileIterativeParsed(int start, int stop) {
    if (iterativeParseFileListener != null) {
      iterativeParseFileListener.accept(this, start, stop);
    }
    window().repaint();
  }

  @Override
  public void updateModelOnDiff(Diff diff, boolean isUndo) {
    if (updateModelOnDiffListener != null) {
      updateModelOnDiffListener.accept(this, diff, isUndo);
    }
    if (syncPoints != null) {
      syncPoints.updateOnDiff(diff, isUndo);
    }
    window().repaint();
  }

  public void onDiffMade() {
    int docLength = model.document.length();
    if (model.diffModel != null) {
      int diffLength = model.diffModel.length;
      if (debugDiffModel)
        System.out.println("EditorComponent.onDiffMade:  docL=" + docLength
            + ", lineDiffs.length = " + diffLength);
    }

    if (size.y > 0 && LineDiff.notEmpty(model.diffModel)) {
      if (debugDiffModel)
        System.out.println("buildDiffMap in onDiffMade");
      buildDiffMap();
    }
    if (onDiffMadeListener != null) {
      onDiffMadeListener.accept(this);
    }

    checkLineNumbersLayout();

    window().repaint();
  }

  private void checkLineNumbersLayout() {
    if (dpr == 0) return;
    int newDigits = Numbers.numDecimalDigits(Math.max(1, model.document.maxLineNumber));
    if (newDigits != numDigits) {
      internalLayout();
    }
  }

  public void setSyncPoints(SyncPoints syncPoints, boolean left) {
    this.syncPoints = new EditorSyncPoints(syncPoints, left);
  }

  public EditorSyncPoints getSyncPoints() {
    return syncPoints;
  }

  @Override
  public String toString() {
    Uri uri = model().uri;
    String s = super.toString();
    return uri != null ? s + " - " + uri.path : s;
  }

  private void setMergeButtonsFont() {
    mergeButtons.setFont(lineHeight, fonts[CodeElement.bold]);
  }

  private int mergeWidth() {
    return mergeButtons.measure(fonts[CodeElement.bold], g.mCanvas, dpr);
  }

  public void setMergeButtons(Runnable[] actions, BooleanConsumer[] acceptReject, int[] lines) {
    setMergeButtons(actions, acceptReject, lines, false);
  }

  public void setMergeButtons(
      Runnable[] actions, BooleanConsumer[] acceptReject,
      int[] lines, boolean isCodeReview
  ) {
     if (mergeButtons == null) {
       mergeButtons = new MergeButtons();
       mergeButtons.setIcon(isCodeReview
           ? MergeButtons.iconAcceptReject(!mirrored)
           : MergeButtons.iconArrow(mirrored));
       if (colors != null)
         mbColors = colors.codeDiffMergeButtons();
       if (dpr != 0) {
         setMergeButtonsFont();
         internalLayout();
       }
     }
     if (actions != null) mergeButtons.setModel(actions, lines);
     else if (acceptReject != null) mergeButtons.setModel(acceptReject, lines);
     mergeButtons.setColors(lineNumbers.colors());
     mergeButtons.setCodeLineMapping(docToView);
  }

  void buildDiffMap() {
    buildCodeMapRequest = true;
  }

  void buildDiffMapTexture() {
    if (model.diffModel == null) {
      if (debugDiffMap)
        System.err.println("EditorComponent.buildDiffMap: model.diffModel == null");
      return;
    }
    if (debugDiffMap) {
      int docLength = model.document.length();
      int diffLength = model.diffModel.length;
      int visLen = docToView.length();
      boolean diffModelError = docLength != diffLength;
      System.out.println("EditorComponent.buildDiffMap: docL=" + docLength
          + ", visLen=" + visLen
          + ", lineDiffs.length = " + diffLength
          + (diffModelError ? " docLength != diffLength" : ""));
    }

    if (codeMap == null)
      codeMap = g.createTexture();

    int viewDocLength = docToView.length();
    var height = Math.min(size.y, lineHeight * viewDocLength);
    if (!enableDiffAligning)
      viewDocLength = Math.min(viewDocLength, model.diffModel.length);
    int[] mapping = new int[viewDocLength];
    docToView.viewToDocLines(0, viewDocLength, mapping);
    byte[] viewTypes = codeMapViewTypes(mapping, model.diffModel);
    var img = DiffImage.diffImage(model.diffModel, height,
        mapping, viewTypes, colors.codeMapBg);
    codeMap.setContent(img);
    codeMapSize.y = height;
    codeMapViewToDoc = mapping;
  }

  // One type per view row. Alignment blanks stay empty so the editor,
  // map, and hit-test all treat padding the same way.
  private byte[] codeMapViewTypes(int[] mapping, LineDiff[] diffs) {
    byte[] types = new byte[mapping.length];
    for (int i = 0; i < mapping.length; i++) {
      int doc = mapping[i];
      if (doc >= 0 && doc < diffs.length && diffs[doc] != null)
        types[i] = (byte) diffs[doc].type;
    }
    return types;
  }

  public void clearCodeMap() {
    codeMapViewToDoc = null;
    if (codeMap != null)
      codeMap = Disposable.assign(codeMap, null);
  }

  public void setDisableParser(boolean disableParser) {
    // System.out.println("EditorComponent.setDisableParser: " + disableParser);
    this.disableParser = disableParser;
  }

  @Override
  public boolean isDisableParser() {
    return disableParser;
  }

  @Override
  public CodeLineColorScheme getColorScheme() {
    return codeLineColors;
  }

  public UndoBuffer getUndoBuffer() {
    return getUndoBuffer.get();
  }

  public void setCodeMap() {
    // todo: highlight current symbol or selection search...
  }

  // call of this method is required for both:
  // new and in-place edited the data
  public void setCompactViewModel(CompactViewRange[] data, IntConsumer expander) {
    setCompactViewModel(new CompactCodeMapping(data), expander);
  }

  public void setCompactViewModel(CodeLineMapping mapping, IntConsumer expander) {
    docToView = mapping;
    compactModeActions = expander;
    if (mergeButtons != null) {
      mergeButtons.setCodeLineMapping(mapping);
    }
    if (lineHeight != 0) setVScrollPosSilent(vScrollPos);
    if (codeMap != null && model.diffModel != null) buildDiffMap();
  }

  public void clearCompactViewModel() {
    setCompactViewModel(new CodeLineMapping.Id(model), null);
  }

  public boolean canAlignWith() {
    if (syncPoints == null || isLastMouseDownPosUnset()) return false;
    return !hasSyncPoint(computeSyncPoint(lastMouseDownPos));
  }

  public void paste() {
    window().readClipboardText(
        this::handleInsert,
        EditorUi.onError("readClipboardText error: "));
  }

  public void cutCopy(boolean isCut) {
    onCopy(text -> window().writeClipboardText(text,
        org.sudu.experiments.Const.emptyRunnable,
        EditorUi.onError("writeClipboardText error: ")), isCut);
  }

  public void alignWith() {
    if (isLastMouseDownPosUnset()) return;
    syncPoints.setPoint(computeSyncPoint(lastMouseDownPos));
  }

  public void removeAlignment() {
    if (isLastMouseDownPosUnset()) return;
    syncPoints.removeSyncPoint(computeSyncPoint(lastMouseDownPos));
  }

  public int docVersion() {
    return model.document.version();
  }

  private boolean isLastMouseDownPosUnset() {
    return lastMouseDownPos.x == -1 || lastMouseDownPos.y == -1;
  }
}
