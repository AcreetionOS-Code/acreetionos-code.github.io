package is.xyz.mpv;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Surface;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal clean-room Java binding for the libmpv / libplayer JNI libraries
 * shipped in mpv-android. Class name and native signatures are fixed by the
 * prebuilt JNI bridge.
 */
public final class MPVLib {
    public static final MPVLib INSTANCE = new MPVLib();

    public interface EventObserver {
        void event(int eventId);
        void eventProperty(String property);
        void eventProperty(String property, boolean value);
        void eventProperty(String property, long value);
        void eventProperty(String property, double value);
        void eventProperty(String property, String value);
    }

    public interface LogObserver {
        void logMessage(String prefix, int level, String text);
    }

    private static final List<EventObserver> observers = new ArrayList<>();
    private static final List<LogObserver> logObservers = new ArrayList<>();

    static {
        System.loadLibrary("mpv");
        System.loadLibrary("player");
    }

    private MPVLib() {
    }

    public static void addObserver(EventObserver observer) {
        if (observer == null) return;
        synchronized (observers) {
            if (!observers.contains(observer)) observers.add(observer);
        }
    }

    public static void removeObserver(EventObserver observer) {
        synchronized (observers) {
            observers.remove(observer);
        }
    }

    public static void addLogObserver(LogObserver observer) {
        if (observer == null) return;
        synchronized (logObservers) {
            if (!logObservers.contains(observer)) logObservers.add(observer);
        }
    }

    public static void removeLogObserver(LogObserver observer) {
        synchronized (logObservers) {
            logObservers.remove(observer);
        }
    }

    private static EventObserver[] snapshotObservers() {
        synchronized (observers) {
            return observers.toArray(new EventObserver[0]);
        }
    }

    public static void event(int eventId) {
        for (EventObserver observer : snapshotObservers()) {
            try {
                observer.event(eventId);
            } catch (Exception ignored) {
            }
        }
    }

    public static void eventProperty(String property) {
        for (EventObserver observer : snapshotObservers()) {
            try {
                observer.eventProperty(property);
            } catch (Exception ignored) {
            }
        }
    }

    public static void eventProperty(String property, boolean value) {
        for (EventObserver observer : snapshotObservers()) {
            try {
                observer.eventProperty(property, value);
            } catch (Exception ignored) {
            }
        }
    }

    public static void eventProperty(String property, long value) {
        for (EventObserver observer : snapshotObservers()) {
            try {
                observer.eventProperty(property, value);
            } catch (Exception ignored) {
            }
        }
    }

    public static void eventProperty(String property, double value) {
        for (EventObserver observer : snapshotObservers()) {
            try {
                observer.eventProperty(property, value);
            } catch (Exception ignored) {
            }
        }
    }

    public static void eventProperty(String property, String value) {
        for (EventObserver observer : snapshotObservers()) {
            try {
                observer.eventProperty(property, value);
            } catch (Exception ignored) {
            }
        }
    }

    public static void logMessage(String prefix, int level, String text) {
        LogObserver[] arr;
        synchronized (logObservers) {
            arr = logObservers.toArray(new LogObserver[0]);
        }
        for (LogObserver observer : arr) {
            try {
                observer.logMessage(prefix, level, text);
            } catch (Exception ignored) {
            }
        }
    }

    public native void attachSurface(Surface surface);
    public native void command(String[] args);
    public native void create(Context context);
    public native void destroy();
    public native void detachSurface();
    public native Boolean getPropertyBoolean(String name);
    public native Double getPropertyDouble(String name);
    public native Integer getPropertyInt(String name);
    public native String getPropertyString(String name);
    public native Bitmap grabThumbnail(int widthPx);
    public native void init();
    public native void observeProperty(String name, int format);
    public native int setOptionString(String name, String value);
    public native void setPropertyBoolean(String name, boolean value);
    public native void setPropertyDouble(String name, double value);
    public native void setPropertyInt(String name, int value);
    public native void setPropertyString(String name, String value);
}
