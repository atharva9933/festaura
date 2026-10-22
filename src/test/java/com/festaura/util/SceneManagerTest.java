package com.festaura.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

class SceneManagerTest {

    @Test
    void nothingIsShowingBeforeTheStageExists() {
        assertFalse(SceneManager.isShowing(null));
    }

    @Test
    void aNodeWithoutASceneIsNeverShowing() {
        assertFalse(SceneManager.isShowing(new javafx.scene.layout.Pane()));
    }
}
