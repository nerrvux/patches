package app.originisland.extension;

import android.media.session.MediaSession;
import android.util.Log;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Set;

/**
 * Likes and removes the like of the song that plays in Octave, the way its like button does,
 * and tells if the song is liked.
 *
 * Octave keeps the media ids of the liked songs in the set {@code likedIds} of its playback service,
 * and toggles the like of the song that plays when its session gets the custom command below.
 * The playback service is not obfuscated, so both are reached by their names.
 */
@SuppressWarnings("unused")
final class OctaveLikes {

    private static final String TAG = "OriginIslandOctave";

    private static final String ACTION_TOGGLE_LIKE = "com.octave.audio.action.TOGGLE_LIKE";
    private static final String LIKED_IDS_FIELD = "likedIds";

    private static volatile WeakReference<Object> service = new WeakReference<>(null);
    private static Field likedIdsField;

    private OctaveLikes() {
    }

    /**
     * Injection point. Called as the playback service is created.
     */
    static void onServiceCreated(Object playbackService) {
        service = new WeakReference<>(playbackService);
    }

    /**
     * @return If the song is liked, or null if that is not known.
     */
    static Boolean isLiked(String mediaId) {
        try {
            Object playbackService = service.get();
            if (playbackService == null || mediaId == null || mediaId.isEmpty()) {
                return null;
            }

            if (likedIdsField == null) {
                Field field = playbackService.getClass().getDeclaredField(LIKED_IDS_FIELD);
                field.setAccessible(true);
                likedIdsField = field;
            }

            Object likedIds = likedIdsField.get(playbackService);
            return likedIds instanceof Set ? ((Set<?>) likedIds).contains(mediaId) : null;
        } catch (Throwable ex) {
            Log.e(TAG, "isLiked failure", ex);
            return null;
        }
    }

    /**
     * Toggles the like of the song that plays by sending the command of Octave's like button
     * to its own session, which Octave accepts from itself.
     *
     * @return If the command was sent.
     */
    static boolean toggleLike(MediaSession session) {
        try {
            if (session == null) {
                return false;
            }
            session.getController().getTransportControls().sendCustomAction(ACTION_TOGGLE_LIKE, null);
            return true;
        } catch (Throwable ex) {
            Log.e(TAG, "toggleLike failure", ex);
            return false;
        }
    }
}
