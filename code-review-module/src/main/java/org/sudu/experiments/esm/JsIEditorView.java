package org.sudu.experiments.esm;

import org.sudu.experiments.diff.JsEditorViewController;
import org.sudu.experiments.js.JsArrayReader;
import org.sudu.experiments.js.JsDisposable;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.core.JSString;

public interface JsIEditorView extends JsView {
  void setText(JSString t);
  JSString getText();
  void setPosition(JsPosition selectionOrPosition);
  JsPosition getPosition();

  JsITextModel getModel();

  JsDisposable registerDefinitionProvider(JSObject languageSelector, JsDefinitionProvider provider);
  JsDisposable registerDeclarationProvider(JSObject languageSelector, JsDeclarationProvider provider);
  JsDisposable registerReferenceProvider(JSObject languageSelector, JsReferenceProvider provider);
  JsDisposable registerDocumentHighlightProvider(JSObject languageSelector, JsDocumentHighlightProvider provider);
  JsDisposable registerEditorOpener(JsCodeEditorOpener opener);
  void revealLineInCenter(int line);
  void revealLine(int line);
  void revealPosition(JsPosition position);

  /**
   * Selects the given range, optionally scrolling it into view.
   *
   * <p>Line numbers and columns are 1-based, matching {@link JsPosition}.
   * The caret is placed at the range start.
   *
   * @param shouldReveal        true to scroll the range start into view
   *                            vertically and horizontally, false to only select
   * @param fireVScrollListener whether to notify the observer registered with
   *                            {@link #setVScrollListener} when the call
   *                            changed the vertical scroll position. Diff pane
   *                            synchronization is not affected.
   */
  void selectAndReveal(JsRange range, boolean shouldReveal, boolean fireVScrollListener);

  void highlightRanges(JsArrayReader<JsRange> ranges);
  void selectNextRange();
  void selectPrevRange();

  JsEditorViewController getController();
  void setReadonly(boolean flag);

  /**
   * Called with the absolute vertical scroll position, in device pixels,
   * on every user driven vertical scroll: mouse wheel, scrollbar drag,
   * keyboard paging, caret reveal and {@link #setVScrollPos}.
   *
   * Note the editor is rendered to a canvas and has no DOM scrollbar,
   * so this callback is the only way to observe its vertical scroll.
   */
  @JSFunctor
  interface VScrollListener extends JSObject {
    void onVScroll(int vScrollPos);
  }

  /** Registers a vertical scroll observer, replacing any previous one. */
  void setVScrollListener(VScrollListener listener);

  /**
   * Called with the caret's line, 1-based to match {@link #getPosition},
   * whenever the caret moves to a different line: arrow keys, Home/End,
   * Page Up/Down, mouse click and drag, goto definition/declaration and
   * {@link #setPosition}.
   *
   * Column-only moves within one line are not reported.
   */
  @JSFunctor
  interface CaretListener extends JSObject {
    void onCaretLine(int lineNumber);
  }

  /** Registers a caret line observer, replacing any previous one. */
  void setCaretListener(CaretListener listener);

  /** Current vertical scroll position, in device pixels. */
  int getVScrollPos();

  /** Sets the vertical scroll position, in device pixels. Notifies the listener. */
  void setVScrollPos(int vScrollPos);

  /**
   * Shows or hides the vertical scroll bar. When hidden the bar is not drawn
   * and takes no mouse input, but wheel, keyboard and {@link #setVScrollPos}
   * still scroll the view.
   */
  void setVScrollVisible(boolean visible);

  /**
   * Shows or hides the code map, the colored strip of inserted, deleted and
   * edited lines. Drawn only when a diff model is set. When hidden the strip
   * is not drawn and the map itself takes no mouse input; its width is
   * returned to the text. The vertical scroll bar on that edge still
   * receives clicks when the content is taller than the viewport.
   */
  void setCodeMapVisible(boolean visible);

  /** Height of a single line, in device pixels. */
  int getLineHeight();

  /**
   * Font size the editor rasterizes text at, in device pixels - the same unit as
   * every other pixel value this API reports. Divide by
   * {@link #getDevicePixelRatio} for the CSS pixels a DOM element needs.
   *
   * This is the size the editor's font was created with, so it is not rounded
   * and dividing it back by the device pixel ratio returns the exact CSS pixel
   * size, including on fractional ratios such as 1.25.
   *
   * 0 before the editor has resolved its font.
   */
  double getFontSize();

  /**
   * CSS font family name the editor renders text with, e.g. {@code "Consolas"}.
   *
   * null before the editor has resolved its font.
   */
  JSString getFontFamily();

  /** Number of lines that fit in the editor viewport. */
  int getViewportRows();

  /** Document line count. */
  int getNumLines();

  /** Maximum vertical scroll position, in device pixels. */
  int getMaxVScrollPos();

  /** Editor height in device pixels. */
  int getEditorHeight();

  /** Window.devicePixelRatio, used to convert device pixels to CSS pixels. */
  double getDevicePixelRatio();
}
