package org.sudu.experiments.esm;

import org.sudu.experiments.js.JsArrayReader;
import org.teavm.jso.JSProperty;

public interface JsSideDiffView extends JsView {
  void setModel(JsITextDiffModel model);

  @JSProperty
  boolean getLeft();

  int getVScrollPos();
  void setVScrollPos(int vScrollPos);
  void setVScrollListener(JsIEditorView.VScrollListener listener);
  void setVScrollVisible(boolean visible);

  /**
   * Shows or hides the code map, the colored strip of inserted, deleted and
   * edited lines. When hidden the strip is not drawn and the map itself
   * takes no mouse input; its width is returned to the text. The vertical
   * scroll bar on that edge still receives clicks when the content is taller
   * than the viewport.
   */
  void setCodeMapVisible(boolean visible);

  void highlightRanges(JsArrayReader<JsRange> ranges);
  void selectNextRange();
  void selectPrevRange();
}
