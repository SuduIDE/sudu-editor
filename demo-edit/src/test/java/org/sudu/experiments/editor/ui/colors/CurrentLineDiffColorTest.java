package org.sudu.experiments.editor.ui.colors;

import org.junit.jupiter.api.Test;
import org.sudu.experiments.diff.DiffTypes;
import org.sudu.experiments.math.Color;
import org.sudu.experiments.math.ColorOp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class CurrentLineDiffColorTest {

  @Test
  void currentLineDiffColorMapsLineTypes() {
    EditorColorScheme scheme = EditorColorScheme.darculaIdeaColorScheme();
    CodeLineColorScheme line = scheme.editorCodeLineScheme();

    assertEquals(line.currentLineBg, line.currentLineDiffColor(DiffTypes.DEFAULT));
    assertEquals(line.currentLineDeletedBg, line.currentLineDiffColor(DiffTypes.DELETED));
    assertEquals(line.currentLineInsertedBg, line.currentLineDiffColor(DiffTypes.INSERTED));
    assertEquals(line.currentLineEditedBg, line.currentLineDiffColor(DiffTypes.EDITED));
    assertEquals(line.diff.editedColor2, line.currentLineDiffColor(DiffTypes.EDITED2));
  }

  @Test
  void caretDiffBlendMovesFortyPercentTowardCurrentLine() {
    EditorColorScheme scheme = EditorColorScheme.darkIdeaColorScheme();
    Color region = new Color(0, 0, 0, 255);
    Color caret = new Color(250, 10, 10, 255);
    scheme.editor.currentLineBg = caret;
    DiffColors diff = new DiffColors(region, region, region, region);

    scheme.editor.setCurrentLineDiffDefaults(diff, false, false, false, false);

    Color expected = ColorOp.blend(region, caret, EditorColors.currentLineDiffBlend);
    assertEquals(0.4f, EditorColors.currentLineDiffBlend);
    assertEquals(expected, scheme.editor.currentLineDeletedBg);
    assertEquals(expected, scheme.editor.currentLineInsertedBg);
    assertEquals(expected, scheme.editor.currentLineEditedBg);
  }

  @Test
  void refreshKeepsExplicitCaretColorsAndRebuildsTheRest() {
    EditorColorScheme scheme = EditorColorScheme.darkIdeaColorScheme();
    scheme.modify(EditorColorScheme.CurrentLineDeletedBackground, new Color("#ff00ff"));
    Color kept = scheme.editor.currentLineDeletedBg;
    Color oldInserted = scheme.editor.currentLineInsertedBg;

    scheme.modify(EditorColorScheme.CurrentLineBackground, new Color("#ffffff"));
    scheme.refreshUnsetCurrentLineDiffColors(true, false, false, false);

    assertEquals(kept, scheme.editor.currentLineDeletedBg);
    Color rebuilt = ColorOp.blend(
        scheme.codeDiffBg.insertedColor,
        scheme.editor.currentLineBg,
        EditorColors.currentLineDiffBlend);
    assertEquals(rebuilt, scheme.editor.currentLineInsertedBg);
    assertNotEquals(oldInserted, scheme.editor.currentLineInsertedBg);
    assertEquals(ColorOp.blend(
        scheme.codeDiffBg.editedColor,
        scheme.editor.currentLineBg,
        EditorColors.currentLineDiffBlend), scheme.editor.currentLineEditedBg);
  }

  @Test
  void applyThemeColorFinalizesCaretColors() {
    EditorColorScheme scheme = EditorColorScheme.darkIdeaColorScheme();
    Color oldInserted = scheme.editor.currentLineInsertedBg;

    scheme.applyThemeColor(EditorColorScheme.CurrentLineBackground, new Color("#ffffff"));

    assertEquals(ColorOp.blend(
        scheme.codeDiffBg.insertedColor,
        scheme.editor.currentLineBg,
        EditorColors.currentLineDiffBlend), scheme.editor.currentLineInsertedBg);
    assertNotEquals(oldInserted, scheme.editor.currentLineInsertedBg);

    scheme.applyThemeColor(EditorColorScheme.CurrentLineDeletedBackground, new Color("#ff00ff"));
    Color kept = scheme.editor.currentLineDeletedBg;
    assertEquals(ColorOp.blend(scheme.editor.bg, new Color("#ff00ff")), kept);

    scheme.applyThemeColor(EditorColorScheme.CurrentLineEdited2Background, new Color("#0000ff"));
    Color keptEdited2 = scheme.editor.currentLineEdited2Bg;
    assertEquals(ColorOp.blend(scheme.editor.bg, new Color("#0000ff")), keptEdited2);

    scheme.applyThemeColor(EditorColorScheme.CurrentLineBackground, new Color("#00ff00"));

    assertEquals(kept, scheme.editor.currentLineDeletedBg);
    assertEquals(keptEdited2, scheme.editor.currentLineEdited2Bg);
    assertEquals(ColorOp.blend(
        scheme.codeDiffBg.insertedColor,
        scheme.editor.currentLineBg,
        EditorColors.currentLineDiffBlend), scheme.editor.currentLineInsertedBg);
  }
}
