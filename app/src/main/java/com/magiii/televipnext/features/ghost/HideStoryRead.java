package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;

/**
 * Compatibility helper for story-view RPC detection; per-chat policy routing lives in
 * {@link GhostRpcClassifier} and {@link GhostPolicy}.
 */
public class HideStoryRead {

    public static boolean isReadStoriesRequest(Object object) {
        return ClassLoad.isTlInstance(object, ClassNames.TL_STORIES_READ_STORIES, "TL_stories_readStories")
                || ClassLoad.isTlInstance(object, ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS, "TL_stories_incrementStoryViews");
    }
}
