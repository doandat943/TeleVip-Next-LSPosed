package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;

/**
 * Compatibility helper for typing status detection; granular text vs media classification
 * and per-chat policy live in {@link GhostRpcClassifier} and {@link GhostPolicy}.
 */
public class HideTyping {

    public static boolean isTypingRequest(Object object) {
        return ClassLoad.isTlInstance(object, ClassNames.TL_MESSAGES_SET_TYPING, "TL_messages_setTyping")
                || ClassLoad.isTlInstance(object, ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING, "TL_messages_setEncryptedTyping");
    }
}
