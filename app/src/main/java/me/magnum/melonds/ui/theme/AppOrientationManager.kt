package me.magnum.melonds.ui.theme

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceManager
import me.magnum.melonds.domain.model.AppOrientation
import java.lang.ref.WeakReference

object AppOrientationManager {
    const val PREF_KEY = "app_orientation"

    private val trackedActivities = mutableListOf<WeakReference<Activity>>()
    private val lockedByManagerActivities = mutableListOf<WeakReference<Activity>>()

    @Volatile
    private var callbacksRegistered = false

    fun registerLifecycleCallbacks(app: Application) {
        if (callbacksRegistered) return
        synchronized(this) {
            if (callbacksRegistered) return
            callbacksRegistered = true
            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    trackActivity(activity)
                    enforceOnLifecycleEvent(activity)
                }

                override fun onActivityStarted(activity: Activity) {
                    trackActivity(activity)
                }

                override fun onActivityResumed(activity: Activity) {
                    trackActivity(activity)
                    enforceOnLifecycleEvent(activity)
                }

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

                override fun onActivityDestroyed(activity: Activity) {
                    untrackActivity(activity)
                }
            })
        }
    }

    fun getOrientation(context: Context): AppOrientation {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return AppOrientation.fromPrefValue(prefs.getString(PREF_KEY, AppOrientation.AUTO.prefValue))
    }

    fun isLocked(context: Context): Boolean = getOrientation(context) != AppOrientation.AUTO

    fun applyToActivity(
        activity: Activity,
        orientation: AppOrientation = getOrientation(activity),
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (activity.javaClass.simpleName == "QuickResumeActivity") return false

        val target = orientation.systemOrientation
        if (activity.requestedOrientation == target) {
            return false
        }
        return runCatching {
            activity.requestedOrientation = target
            true
        }.getOrDefault(false)
    }

    fun applyAll(orientation: AppOrientation) {
        val applyBlock = {
            val snapshot = snapshotTrackedActivities()
            if (orientation == AppOrientation.AUTO) {
                clearAllLockedMarks()
            } else {
                snapshot.forEach { markLockedByManager(it) }
            }
            snapshot.forEach { activity ->
                applyToActivity(activity, orientation)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyBlock()
        } else {
            Handler(Looper.getMainLooper()).post(applyBlock)
        }
    }

    private fun enforceOnLifecycleEvent(activity: Activity) {
        val orientation = getOrientation(activity)
        if (orientation != AppOrientation.AUTO) {
            markLockedByManager(activity)
            applyToActivity(activity, orientation)
        } else if (unmarkLockedByManager(activity)) {
            applyToActivity(activity, AppOrientation.AUTO)
        }
    }

    private fun trackActivity(activity: Activity) {
        synchronized(trackedActivities) {
            trackedActivities.removeAll { ref ->
                val item = ref.get()
                item == null || item === activity
            }
            trackedActivities.add(WeakReference(activity))
        }
    }

    private fun untrackActivity(activity: Activity) {
        synchronized(trackedActivities) {
            trackedActivities.removeAll { ref ->
                val item = ref.get()
                item == null || item === activity
            }
        }
        unmarkLockedByManager(activity)
    }

    private fun snapshotTrackedActivities(): List<Activity> {
        synchronized(trackedActivities) {
            val result = mutableListOf<Activity>()
            val iterator = trackedActivities.iterator()
            while (iterator.hasNext()) {
                val activity = iterator.next().get()
                if (activity == null || activity.isFinishing || activity.isDestroyed) {
                    iterator.remove()
                } else {
                    result.add(activity)
                }
            }
            return result
        }
    }

    private fun markLockedByManager(activity: Activity) {
        synchronized(lockedByManagerActivities) {
            lockedByManagerActivities.removeAll { ref ->
                val item = ref.get()
                item == null || item === activity
            }
            lockedByManagerActivities.add(WeakReference(activity))
        }
    }

    private fun unmarkLockedByManager(activity: Activity): Boolean {
        synchronized(lockedByManagerActivities) {
            var removed = false
            val iterator = lockedByManagerActivities.iterator()
            while (iterator.hasNext()) {
                val item = iterator.next().get()
                if (item == null) {
                    iterator.remove()
                } else if (item === activity) {
                    iterator.remove()
                    removed = true
                }
            }
            return removed
        }
    }

    private fun clearAllLockedMarks() {
        synchronized(lockedByManagerActivities) {
            lockedByManagerActivities.clear()
        }
    }
}
