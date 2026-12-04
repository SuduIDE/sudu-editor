package org.sudu.experiments.editor.ui.colors;

import org.sudu.experiments.math.Color;
import org.sudu.experiments.math.ColorOp;

public class EditorColors {
  public Color cursor;
  public Color bg;
  public Color numbersVLine;
  public Color footerFill;
  public Color selectionBg;
  public Color highlightRangesBg;
  public Color definitionBg;
  public Color usageBg;
  public Color scrollBarBg;
  public Color scrollBarLine;
  public Color currentLineBg;
  public Color currentLineDeletedBg;
  public Color currentLineInsertedBg;
  public Color currentLineEditedBg;
  public Color currentLineEdited2Bg;

  private EditorColors(
      Color cursor,
      Color bg,
      Color numbersVLine,
      Color footerFill,
      Color selectionBg,
      Color highlightRangesBg,
      Color definitionBg,
      Color usageBg,
      Color scrollBarBg,
      Color scrollBarLine,
      Color currentLineBg
  ) {
    this.cursor = cursor;
    this.bg = bg;
    this.numbersVLine = numbersVLine;
    this.footerFill = footerFill;
    this.selectionBg = selectionBg;
    this.highlightRangesBg = highlightRangesBg;
    this.definitionBg = definitionBg;
    this.usageBg = usageBg;
    this.scrollBarBg = scrollBarBg;
    this.scrollBarLine = scrollBarLine;
    this.currentLineBg = currentLineBg;
  }

  static final float currentLineDiffBlend = 0.4f;

  public void setCurrentLineDiffDefaults(
      DiffColors diff,
      boolean keepDeleted,
      boolean keepInserted,
      boolean keepEdited,
      boolean keepEdited2
  ) {
    if (!keepDeleted)
      currentLineDeletedBg = ColorOp.blend(diff.deletedColor, currentLineBg, currentLineDiffBlend);
    if (!keepInserted)
      currentLineInsertedBg = ColorOp.blend(diff.insertedColor, currentLineBg, currentLineDiffBlend);
    if (!keepEdited)
      currentLineEditedBg = ColorOp.blend(diff.editedColor, currentLineBg, currentLineDiffBlend);
    if (!keepEdited2)
      currentLineEdited2Bg = ColorOp.blend(diff.editedColor2, currentLineBg, currentLineDiffBlend);
  }

  public static EditorColors darculaIdeaColorScheme() {
    return new EditorColors(
        new Color(IdeaCodeColors.Darcula.cursor),
        new Color(IdeaCodeColors.Darcula.editBg),
        new Color(IdeaCodeColors.Darcula.editNumbersVLine),
        new Color(IdeaCodeColors.Darcula.editFooterFill),
        new Color(IdeaCodeColors.Darcula.editSelectedBg),
        new Color(IdeaCodeColors.Darcula.highlightRangeBg),
        new Color(IdeaCodeColors.Darcula.definitionBgColor),
        new Color(IdeaCodeColors.Darcula.usageBgColor),
        new Color(IdeaCodeColors.Darcula.scrollBarBg),
        new Color(IdeaCodeColors.Darcula.scrollBarLine),
        new Color(IdeaCodeColors.Darcula.caretBg)
    );
  }

  public static EditorColors darkIdeaColorScheme() {
    return new EditorColors(
        new Color(IdeaCodeColors.Dark.cursor),
        new Color(IdeaCodeColors.Dark.editBg),
        new Color(IdeaCodeColors.Dark.editNumbersVLine),
        new Color(IdeaCodeColors.Dark.editFooterFill),
        new Color(IdeaCodeColors.Dark.editSelectedBg),
        new Color(IdeaCodeColors.Dark.highlightRangeBg),
        new Color(IdeaCodeColors.Dark.definitionBgColor),
        new Color(IdeaCodeColors.Dark.usageBgColor),
        new Color(IdeaCodeColors.Dark.scrollBarBg),
        new Color(IdeaCodeColors.Dark.scrollBarLine),
        new Color(IdeaCodeColors.Dark.caretBg)
    );
  }

  public static EditorColors lightIdeaColorScheme() {
    return new EditorColors(
        new Color(IdeaCodeColors.Light.cursor),
        new Color(IdeaCodeColors.Light.editBg),
        new Color(IdeaCodeColors.Light.editNumbersVLine),
        new Color(IdeaCodeColors.Light.editFooterFill),
        new Color(IdeaCodeColors.Light.editSelectedBg),
        new Color(IdeaCodeColors.Light.highlightRangeBg),
        new Color(IdeaCodeColors.Light.definitionBgColor),
        new Color(IdeaCodeColors.Light.usageBgColor),
        new Color(IdeaCodeColors.Light.scrollBarBg),
        new Color(IdeaCodeColors.Light.scrollBarLine),
        new Color(IdeaCodeColors.Light.caretBg)
    );
  }
}
