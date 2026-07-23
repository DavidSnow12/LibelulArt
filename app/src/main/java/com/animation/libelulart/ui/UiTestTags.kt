package com.animation.libelulart.ui

object UiTestTags {
    const val HOME_ROOT = "home:root"
    const val HOME_CREATE_BUTTON = "home:createProject"
    const val HOME_REFRESH_BUTTON = "home:refreshProjects"
    const val HOME_EMPTY_STATE = "home:emptyState"
    const val HOME_DELETE_DIALOG = "home:deleteDialog"
    const val HOME_DELETE_CONFIRM = "home:deleteDialog:confirm"
    const val HOME_DELETE_CANCEL = "home:deleteDialog:cancel"

    const val TOOLBAR_ROOT = "toolbar:root"
    const val TOOLBAR_UNDO = "toolbar:undo"
    const val TOOLBAR_REDO = "toolbar:redo"
    const val TOOLBAR_HOME = "toolbar:home"
    const val TOOLBAR_SETTINGS = "toolbar:settings"
    const val TOOLBAR_SETTINGS_MENU = "toolbar:settingsMenu"
    const val TOOLBAR_NEW_PROJECT = "toolbar:menu:newProject"
    const val TOOLBAR_SAVE_NOW = "toolbar:menu:saveNow"
    const val TOOLBAR_PROJECT_SETTINGS = "toolbar:menu:projectSettings"
    const val TOOLBAR_SCENES = "toolbar:menu:scenes"
    const val TOOLBAR_EXPORT = "toolbar:menu:export"
    const val TOOLBAR_SCENE_PREVIOUS = "toolbar:scene:previous"
    const val TOOLBAR_SCENE_NEXT = "toolbar:scene:next"
    const val TOOLBAR_SCENE_STATUS = "toolbar:scene:status"
    const val TOOLBAR_BRUSH_COLOR = "toolbar:brushColor"
    const val TOOLBAR_LASSO_TOOL = "toolbar:lasso"
    const val TOOLBAR_TRANSFORM_TOOL = "toolbar:transform"
    const val TOOLBAR_TEXT_TOOL = "toolbar:text"
    const val TOOLBAR_TEXT_IMPORT_FONT = "toolbar:text:importFont"

    const val TEXT_DIALOG_ROOT = "textDialog:root"
    const val TEXT_DIALOG_INPUT = "textDialog:input"
    const val TEXT_DIALOG_FONT_FAMILY = "textDialog:fontFamily"
    const val TEXT_DIALOG_SIZE = "textDialog:size"
    const val TEXT_DIALOG_COLOR_SWATCH = "textDialog:colorSwatch"
    const val TEXT_DIALOG_ALIGN_LEFT = "textDialog:alignLeft"
    const val TEXT_DIALOG_ALIGN_CENTER = "textDialog:alignCenter"
    const val TEXT_DIALOG_ALIGN_RIGHT = "textDialog:alignRight"
    const val TEXT_DIALOG_BUBBLE_NONE = "textDialog:bubble:none"
    const val TEXT_DIALOG_BUBBLE_SPEECH = "textDialog:bubble:speech"
    const val TEXT_DIALOG_BUBBLE_THOUGHT = "textDialog:bubble:thought"
    const val TEXT_DIALOG_BUBBLE_SHOUT = "textDialog:bubble:shout"
    const val TEXT_DIALOG_CONFIRM = "textDialog:confirm"
    const val TEXT_DIALOG_CANCEL = "textDialog:cancel"

    const val EXPORT_DIALOG_ROOT = "exportDialog:root"
    const val EXPORT_DIALOG_CONFIRM = "exportDialog:confirm"
    const val EXPORT_DIALOG_CANCEL = "exportDialog:cancel"
    const val EXPORT_DIALOG_FPS_INPUT = "exportDialog:fpsInput"
    const val EXPORT_DIALOG_MANUAL_RANGE = "exportDialog:range:manual"
    const val EXPORT_DIALOG_ALL_RANGE = "exportDialog:range:all"
    const val EXPORT_DIALOG_START_INPUT = "exportDialog:startInput"
    const val EXPORT_DIALOG_END_INPUT = "exportDialog:endInput"
    const val EXPORT_DIALOG_ERROR = "exportDialog:error"

    const val SCENE_DIALOG_ROOT = "sceneDialog:root"
    const val SCENE_DIALOG_CREATE = "sceneDialog:create"
    const val SCENE_DIALOG_DUPLICATE = "sceneDialog:duplicate"
    const val SCENE_DIALOG_DELETE = "sceneDialog:delete"
    const val SCENE_DIALOG_NAME_INPUT = "sceneDialog:nameInput"
    const val SCENE_DIALOG_CONFIRM = "sceneDialog:confirm"
    const val SCENE_DIALOG_CLOSE = "sceneDialog:close"

    const val PROJECT_SHEET_ROOT = "projectSheet:root"
    const val PROJECT_SHEET_NAME_INPUT = "projectSheet:nameInput"
    const val PROJECT_SHEET_FPS_INPUT = "projectSheet:fpsInput"
    const val PROJECT_SHEET_WIDTH_INPUT = "projectSheet:widthInput"
    const val PROJECT_SHEET_HEIGHT_INPUT = "projectSheet:heightInput"
    const val PROJECT_SHEET_COLOR_SWATCH = "projectSheet:colorSwatch"
    const val PROJECT_SHEET_CONFIRM = "projectSheet:confirm"
    const val PROJECT_SHEET_CANCEL = "projectSheet:cancel"

    const val TIMELINE_RULER = "timeline:ruler"
    const val TIMELINE_SURFACE = "timeline:surface"
    const val TIMELINE_HEADER = "timeline:header"
    const val TIMELINE_PLAY = "timeline:play"
    const val TIMELINE_ONION = "timeline:onionSkin"
    const val TIMELINE_LAYERS = "timeline:layers"
    const val TIMELINE_SELECTION = "timeline:selection"
    const val TIMELINE_RANGE = "timeline:range"
    const val TIMELINE_RIPPLE = "timeline:ripple"
    const val TIMELINE_CLEAR_RANGE = "timeline:clearRange"
    const val TIMELINE_DUPLICATE_SELECTION = "timeline:duplicateSelection"
    const val TIMELINE_DELETE_SELECTION = "timeline:deleteSelection"
    const val TIMELINE_CANCEL_SELECTION = "timeline:cancelSelection"
    const val TIMELINE_ADD_FRAME = "timeline:addFrame"
    const val TIMELINE_DUPLICATE_FRAME = "timeline:duplicateFrame"
    const val TIMELINE_DELETE_FRAME = "timeline:deleteFrame"

    const val CANVAS_SELECTION_PANEL = "canvasSelection:panel"
    const val CANVAS_SELECTION_ACTION_FREE_DEFORM = "canvasSelection:action:freeDeform"
    const val CANVAS_SELECTION_ACTION_ROTATE_CCW = "canvasSelection:action:rotateCcw"
    const val CANVAS_SELECTION_ACTION_ROTATE_CW = "canvasSelection:action:rotateCw"
    const val CANVAS_SELECTION_ACTION_FLIP_HORIZONTAL = "canvasSelection:action:flipHorizontal"
    const val CANVAS_SELECTION_ACTION_FLIP_VERTICAL = "canvasSelection:action:flipVertical"
    const val CANVAS_SELECTION_ACTION_COPY = "canvasSelection:action:copy"
    const val CANVAS_SELECTION_ACTION_PASTE = "canvasSelection:action:paste"
    const val CANVAS_SELECTION_ACTION_CANCEL = "canvasSelection:action:cancel"
    const val TRANSFORM_HUD = "transformHud:root"
    const val TRANSFORM_HUD_ROTATE_CCW = "transformHud:rotateCcw"
    const val TRANSFORM_HUD_ROTATE_CW = "transformHud:rotateCw"
    const val TRANSFORM_HUD_FLIP_HORIZONTAL = "transformHud:flipHorizontal"
    const val TRANSFORM_HUD_FLIP_VERTICAL = "transformHud:flipVertical"
    const val TRANSFORM_HUD_COPY = "transformHud:copy"
    const val TRANSFORM_HUD_PASTE = "transformHud:paste"
    const val TRANSFORM_HUD_CANCEL = "transformHud:cancel"
    const val TRANSFORM_HUD_HANDLES_FOUR = "transformHud:handles4"
    const val TRANSFORM_HUD_HANDLES_EIGHT = "transformHud:handles8"

    fun homeProjectCard(projectId: String): String = "home:projectCard:$projectId"

    fun homeProjectMenuButton(projectId: String): String = "home:projectMenu:$projectId"

    fun homeProjectEditAction(projectId: String): String = "home:projectEdit:$projectId"

    fun homeProjectDeleteAction(projectId: String): String = "home:projectDelete:$projectId"

    fun homeProjectActiveScene(projectId: String): String = "home:activeScene:$projectId"

    fun sceneDialogItem(sceneId: Long): String = "sceneDialog:item:$sceneId"

    fun sceneDialogActiveBadge(sceneId: Long): String = "sceneDialog:active:$sceneId"

    fun projectSheetPreset(label: String): String = "projectSheet:preset:${label.toTagSegment()}"

    fun exportDialogFormat(format: String): String = "exportDialog:format:${format.toTagSegment()}"

    fun exportDialogSceneScope(scope: String): String = "exportDialog:sceneScope:${scope.toTagSegment()}"

    fun exportDialogBackground(mode: String): String = "exportDialog:background:${mode.toTagSegment()}"

    fun exportDialogQuality(label: String): String = "exportDialog:quality:${label.toTagSegment()}"

    // ── Layer panel ──────────────────────────────────────────────────────
    const val LAYER_PANEL_ROOT = "layerPanel:root"
    const val LAYER_PANEL_ADD = "layerPanel:add"
    const val LAYER_PANEL_DUPLICATE = "layerPanel:duplicate"
    const val LAYER_PANEL_DELETE = "layerPanel:delete"
    const val LAYER_PANEL_MOVE_UP = "layerPanel:moveUp"
    const val LAYER_PANEL_MOVE_DOWN = "layerPanel:moveDown"
    const val LAYER_PANEL_COMPACT_TOGGLE = "layerPanel:compactToggle"
    const val LAYER_PANEL_MERGE_DOWN = "layerPanel:mergeDown"
    const val LAYER_PANEL_FLATTEN = "layerPanel:flatten"

    fun layerRow(layerIndex: Int): String = "layerPanel:row:$layerIndex"
    fun layerVisibility(layerIndex: Int): String = "layerPanel:visibility:$layerIndex"
    fun layerOpacity(layerIndex: Int): String = "layerPanel:opacity:$layerIndex"
    fun layerFilter(layerIndex: Int): String = "layerPanel:filter:$layerIndex"
    fun layerFilterAmount(layerIndex: Int): String = "layerPanel:filterAmount:$layerIndex"
    fun layerLock(layerIndex: Int): String = "layerPanel:lock:$layerIndex"
    fun layerName(layerIndex: Int): String = "layerPanel:name:$layerIndex"

    // ── Timeline markers ─────────────────────────────────────────────────
    const val TIMELINE_MARKER_LANE = "timeline:markerLane"
    const val TIMELINE_CAMERA_LANE = "timeline:cameraLane"
    fun timelineCameraKeyframe(id: Long): String = "timeline:cameraKeyframe:$id"

    fun timelineMarker(markerId: Long): String = "timeline:marker:$markerId"

    // ── Audio clips (Fase 8) ──────────────────────────────────────────────
    const val AUDIO_IMPORT_FAB = "audio:importFab"
    const val TIMELINE_AUDIO_LANE = "timeline:audioLane"

    fun timelineAudioClip(clipId: Long): String = "timeline:audioClip:$clipId"

    // ── Onboarding (Fase 7) ───────────────────────────────────────────────
    const val ONBOARDING_OVERLAY = "onboarding:overlay"
    const val ONBOARDING_CARD = "onboarding:card"
    const val ONBOARDING_TITLE = "onboarding:title"
    const val ONBOARDING_BODY = "onboarding:body"
    const val ONBOARDING_NEXT = "onboarding:next"
    const val ONBOARDING_SKIP = "onboarding:skip"
    const val TOOLBAR_SHOW_ONBOARDING = "toolbar:menu:showOnboarding"

    fun onboardingStepGlyph(index: Int): String = "onboarding:glyph:$index"

    private fun String.toTagSegment(): String {
        return lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "value" }
    }
}
