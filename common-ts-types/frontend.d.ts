import { IDisposable } from "./common";

export interface Uri {
  scheme?: string,
  authority?: string,
  path?: string
}

export interface IEvent<T> {
  /**
   * Registers disposable event callback
   *
   * When event is fired, a new value V will be delivered to all listeners that were registered at the moment when the value V processing started.
   * It means that if listener A disposes listener B during processing of value V, listener B will still receive value V.
   * @param listener callback to be called when event is fired
   */
  (listener: (e: T) => any): IDisposable;
}

// Monaco like IPosition line and column starts with 1:
//      1st line has number 1,
//      first char column is 1, 1st glyph is between column 1 and column 2
export interface IPosition {
  column: number,
  lineNumber: number
}

export enum _SemanticTokenType {
  Namespace = 'namespace', // For identifiers that declare or reference a namespace, module, or package.
  Class = 'class', // For identifiers that declare or reference a class type.
  Enum = 'enum', // For identifiers that declare or reference an enumeration type.
  Interface = 'interface', // For identifiers that declare or reference an interface type.
  Struct = 'struct', // For identifiers that declare or reference a struct type.
  TypeParameter = 'typeParameter', // For identifiers that declare or reference a type parameter.
  Type = 'type', // For identifiers that declare or reference a type that is not covered above.
  Parameter = 'parameter', // For identifiers that declare or reference a function or method parameters.
  Variable = 'variable', // For identifiers that declare or reference a local or global variable.
  Property = 'property', // For identifiers that declare or reference a member property, member field, or member variable.
  EnumMember = 'enumMember', // For identifiers that declare or reference an enumeration property, constant, or member.
  Decorator = 'decorator', // For identifiers that declare or reference decorators and annotations.
  Event = 'event', // For identifiers that declare an event property.
  Function = 'function', // For identifiers that declare a function.
  Method = 'method', // For identifiers that declare a member function or method.
  Macro = 'macro', // For identifiers that declare a macro.
  Label = 'label', // For identifiers that declare a label.
  Comment = 'comment', // For tokens that represent a comment.
  String = 'string', // For tokens that represent a string literal.
  Keyword = 'keyword', // For tokens that represent a language keyword.
  Number = 'number', // For tokens that represent a number literal.
  Regexp = 'regexp', // For tokens that represent a regular expression literal.
  Operator = 'operator', // For tokens that represent an operator.
}

export enum _SemanticTokenModifiers {
  Declaration = 'declaration', // For declarations of symbols.
  Definition = 'definition', // For definitions of symbols, for example, in header files.
  Readonly = 'readonly', // For readonly variables and member fields (constants).
  Static = 'static', // For class members (static members).
  Deprecated = 'deprecated', // For symbols that should no longer be used.
  Abstract = 'abstract', // For types and member functions that are abstract.
  Async = 'async', // For functions that are marked async.
  Modification = 'modification', // For variable references where the variable is assigned to.
  Documentation = 'documentation', // For occurrences of symbols in documentation.
  DefaultLibrary = 'defaultLibrary', // For symbols that are part of the standard library.
  Constructor = 'constructor', // java semanticTokenScopes rule
}

export type _SemanticToken = {
  line: number;
  startChar: number;
  length: number;
  legendIdx: number;
  text: string;
};

export type _SemanticTokenColorSettings = {
  foreground?: string
  background?: string
  italic?: boolean
  bold?: boolean
};

export type _SemanticTokenLegendItem = {
  tokenType: string;
  // todo: TBD actual modifiers: _SemanticTokenModifiers[];
  color?: _SemanticTokenColorSettings;
};

// A per-document token dictionary: token type name -> color settings.
// Lets a caller introduce new token types (for example for inline disassembly)
// without extending _SemanticTokenType. Names are free-form and only have to be
// known to the document they are used with.
export type _TokenDictionary = {
  [tokenType: string]: _SemanticTokenColorSettings;
};

export type EditInfo = {
  from: number,
  to: number,
}

export interface ILineToken {
  // literal text of this run
  text: string
  // optional token type looked up in the document token dictionary;
  // omitted => plain default text, as in a document without tokenization.
  // Colors are guaranteed on attached lines (no lineNumber); on a numbered
  // source line they are best-effort and the language parser takes precedence.
  tokenType?: string
}

export interface ILineDescriptor {
  // 1-based source ordinal; omit for attached (for example disassembly) lines
  lineNumber?: number
  // run segments; concatenated they form the line text.
  // A plain line is a single run without tokenType.
  tokens: ILineToken[]
}

export interface ITextModel extends IDisposable {
  language?: string
  uri?: Uri

  getOffsetAt(position: IPosition): number

  getPositionAt(offset: number): IPosition

  getText(): string

  setEditListener(listener: (m: ITextModel, info: EditInfo) => void): void

  setText(newText: string, fireEvent: boolean): void

  // todo: pass through changes from VSCode event
  // applyChanges(changes: TextDocumentContentChangeEvent, undoOrRedoOrUndefined, fireEvent: boolean): void

  setSemanticTokens(legend: _SemanticTokenLegendItem[], semanticTokens: _SemanticToken[]): void
}

// numeration starts from 1
export interface IRange {
  startLineNumber: number,
  startColumn: number,
  endLineNumber: number,
  endColumn: number
}

export interface ICancellationToken {
  isCancellationRequested: boolean
}

export interface ILocation {
  range: IRange,
  uri: Uri
}

export type ProviderValue<T> = T | undefined | null;
export type ProviderResult<T> = ProviderValue<T> | Promise<ProviderValue<T>>;

export const enum DocumentHighlightKind {
  Text = 0,
  Read = 1,
  Write = 2
}

interface IDocumentHighlight {
  range: IRange,
  kind?: DocumentHighlightKind
}

interface IDefinitionProvider {
  provideDefinition(
    model: ITextModel,
    position: IPosition,
    token: ICancellationToken
  ): ProviderResult<ILocation[]>
}

interface IDeclarationProvider {
  provideDeclaration(
    model: ITextModel,
    position: IPosition,
    token: ICancellationToken
  ): ProviderResult<ILocation[]>
}

interface IReferenceProvider {
  provideReferences(
    model: ITextModel,
    position: IPosition,
    context: { includeDeclaration: boolean },
    token: ICancellationToken
  ): ProviderResult<ILocation[]>
}

interface IDocumentHighlightProvider {
  provideDocumentHighlights(
    model: ITextModel,
    position: IPosition,
    token: ICancellationToken
  ): ProviderResult<IDocumentHighlight[]>
}

type SelectionOrPosition = IRange | IPosition;

interface ICodeEditorOpener {
  openCodeEditor(
    source: IEditorView,
    resource: Uri,
    selectionOrPosition?: SelectionOrPosition
  ): boolean | Promise<boolean>;
}

interface ILanguageFilter {
  language?: string
  scheme?: string
}

type LanguageSelector = string | ILanguageFilter | Array<string | ILanguageFilter>;

// function apply(filter:LanguageSelector, model: ITextModel) : boolean {
//    if (Array.isArray(filter)) foreach...
//    else return apply(filter)
// }

// function apply(filter:LanguageFilter, model: ITextModel) : boolean {
//     if (filter.language && model.language && filter.language !== model.language) return false;
//     if (filter.scheme && model.uri.scheme && filter.scheme !== model.uri.scheme) return false;
//     return true;
// }

export const enum ThemeColor {
  // tree view
  TreeViewBackground = 0,
  TreeViewForeground = 1,
  SelectedItemBackground = 2,
  SelectedItemForeground = 3,
  HoveredItemBackground = 4,
  InactiveSelectionBackground = 5,

  AddedResourceForeground = 6,
  DeletedResourceForeground = 7,
  ModifiedResourceForeground = 8,
  IgnoredResourceForeground = 22,

  // window title
  PanelHeaderBackground = 9,
  PanelHeaderForeground = 10,

  // editor
  EditorBackground = 11,
  EditorForeground = 12,
  CurrentLineBorder = 13,
  CurrentLineBackground = 14,

  // editor diff
  DeletedRegionBackground = 15,
  DeletedTextBackground = 16,
  InsertedRegionBackground = 17,
  InsertedTextBackground = 18,
  EditedRegionBackground = 23,
  EditedElementRegionBackground = 24,

  // overview ruler; stored as sent, including alpha
  InsertedCodeMapBackground = 25,
  DeletedCodeMapBackground = 26,
  EditedCodeMapBackground = 27,

  LineNumberForeground = 19,
  ActiveLineNumberForeground = 20,
  LineNumberActiveForeground = 21,

  SyntaxKeyword = 30,
  SyntaxNull,
  SyntaxBoolean,
  SyntaxSemi,
  SyntaxField,
  SyntaxString,
  SyntaxError,
  SyntaxNumeric,
  SyntaxMethod,
  SyntaxComment,
  SyntaxAnnotation,
  SyntaxType,
  SyntaxOperator,
  SyntaxEscapeChar,
  SyntaxCppDirective,
  SyntaxDocumentation,

  CurrentLineDeletedBackground,
  CurrentLineInsertedBackground,
  CurrentLineEditedBackground,
  CurrentLineEdited2Background
}

export type BaseTheme = 'dark' | 'light' | 'darcula';

export type Font = {
  size: number,
  family: string,
  weight: number
}

type WithFonts = {
  uiFont?: Font,
  editorFont?: Font
}

export type Theme = {
  [color in ThemeColor]?: string;
} & {
  baseTheme: BaseTheme;
} & WithFonts | BaseTheme;

export interface HasTheme {
  setTheme(theme: Theme): void
}

export interface Focusable {
  focus(): void
  hasFocus(): boolean
}

// see org.sudu.experiments.esm.JsContextMenuProvider
export const enum ContextMenuActions {
  cut = "Cut",
  copy = "Copy",
  paste = "Paste",
  alignWith = "AlignWith",
  removeAlignment = "RemoveAlignment",
}

export interface ContextMenuProvider {
  showContextMenu(actions: ContextMenuActions[]): void;
}

export interface NotificationsProvider {
  error(message: string): void;
  warn(message: string): void;
  info(message: string): void;
}

export interface ViewController {
  getViewType(): 'folderDiff' | 'fileDiff' | 'editor'

  canNavigateUp(): boolean

  navigateUp(): void

  canNavigateDown(): boolean

  navigateDown(): void

  refresh(): void
}


export type DialogOption = {
  title: string
  isEnabled: boolean
}

export type DialogState = {
  options: DialogOption[]
}

export type DialogButton = {
  title: string
  isDefault?: boolean
  isEnabled: (state: DialogState) => boolean
}

export type DialogInput = {
  title: string
  text: string
  options: DialogOption[]
  buttons: DialogButton[]
}

export type DialogResult = {
  button: DialogButton
  options: DialogOption[]
}

export interface ExternalMessageBar {
  setStatusBarMessage(text: string | null): void
  setToolBarMessage(text: string | null): void
}

export interface ExternalDialogProvider {
  showModalDialog(input: DialogInput): Promise<DialogResult | null>
}

export interface View {
  disconnectFromDom(): void

  reconnectToDom(containerId?: string): void

  getController(): ViewController;

  onControllerUpdate: IEvent<ViewController>

  setExternalDialogProvider(opener: ExternalDialogProvider | null): void

  setExternalMessageBar(statusBar: ExternalMessageBar): void

  setExternalContextMenuProvider(p: ContextMenuProvider): void;

  setNotificationsProvider(listener: NotificationsProvider): void;

  executeMenuAction(action: ContextMenuActions): void;
}

export interface EditorViewController extends ViewController {
  getViewType(): 'editor'

  getSelection(): undefined
}

export interface FileDiffViewController extends ViewController {
  setCompactView(compact: boolean): void;

  getViewType(): 'fileDiff'
}

export interface IEditorView extends View, HasTheme, Focusable {
  setText(text: string): void,

  getText(): string,

  setPosition(position: IPosition): void

  getPosition(): IPosition

  getModel(): ITextModel

  registerDefinitionProvider(languageSelector: LanguageSelector, provider: IDefinitionProvider): IDisposable

  registerDeclarationProvider(languageSelector: LanguageSelector, provider: IDeclarationProvider): IDisposable

  registerReferenceProvider(languageSelector: LanguageSelector, provider: IReferenceProvider): IDisposable

  registerDocumentHighlightProvider(languageSelector: LanguageSelector, provider: IDocumentHighlightProvider): IDisposable

  registerEditorOpener(opener: ICodeEditorOpener): IDisposable

  revealLineInCenter(line: number): void

  revealLine(line: number): void

  revealPosition(position: IPosition): void

  /**
   * Selects `range` and optionally scrolls it into view.
   *
   * The caret is placed at the range start.
   *
   * @param shouldReveal `true` to scroll the start of the range into view
   *        (vertically via reveal-in-center, and horizontally to the caret),
   *        `false` to only select without scrolling
   * @param fireVScrollListener whether to notify the vertical scroll observer
   *        (the {@link EditorView.setVScrollListener} callback, where available)
   *        when the call changed the vertical scroll position. Diff pane
   *        synchronization is not affected.
   */
  selectAndReveal(range: IRange, shouldReveal: boolean, fireVScrollListener: boolean): void

  /**
   * Paints the given ranges as highlights. Pass an empty array or `null` to
   * clear. Java callers: the array is retained by reference until the next
   * call — do not mutate it afterward. JS bridges copy on call, so mutating
   * the JS array afterward is a no-op.
   */
  highlightRanges(ranges: IRange[] | null): void

  /**
   * Selects the next highlight after the caret and reveals it in the center.
   * Scrolls to center the match. The vertical scroll listener fires only when
   * the clamped position changes. No-op if none.
   */
  selectNextRange(): void

  /**
   * Selects the previous highlight before the caret and reveals it in the
   * center. Scrolls to center the match. The vertical scroll listener fires
   * only when the clamped position changes. A caret inside a match skips that
   * match. No-op if none.
   */
  selectPrevRange(): void

  getController(): EditorViewController;

  onControllerUpdate: IEvent<EditorViewController>

  setReadonly(flag: boolean): void
}

export interface EditorView extends IEditorView, IDisposable {
  setModel(model: ITextModel): void
}

export const enum DiffType {
  Same = 0, Added = 1, Deleted = 2, Modified = 3
}

export interface TwoPanelDiff {
  setReadonly(leftReadonly: boolean, rightReadonly: boolean): void
  enableMergeButtons(leftToRight: boolean, rightToLeft: boolean): void
}
