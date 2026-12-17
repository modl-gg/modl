package gg.modl.minecraft.spigot.command;

import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

final class EventMarks implements Listener {
    private static final String CALL_EVENT = "callEvent";
    private static final String FIRE_EVENT = "fireEvent";

    private final Map<Thread, Mark> marks = Collections.synchronizedMap(new WeakHashMap<>());

    static EventMarks register(Plugin plugin, Class<? extends Event> type, Predicate<Event> marked) {
        EventMarks events = new EventMarks();
        plugin.getServer().getPluginManager().registerEvent(type, events, EventPriority.MONITOR, (listener, event) -> {
            if (marked.test(event)) events.mark(Thread.currentThread(), Thread.currentThread().getStackTrace());
        }, plugin, true);
        return events;
    }

    void mark(Thread thread, StackTraceElement[] eventStack) {
        @Nullable Mark mark = Mark.below(eventStack);
        if (mark == null) marks.remove(thread);
        else marks.put(thread, mark);
    }

    boolean enclose(DispatchFrames.Dispatch dispatch) {
        @Nullable Mark mark = marks.get(dispatch.thread());
        return mark != null && mark.encloses(dispatch.frames());
    }

    private static final class Mark {
        private final StackTraceElement[] caller;

        private Mark(StackTraceElement[] caller) {
            this.caller = caller;
        }

        private static @Nullable Mark below(StackTraceElement[] eventStack) {
            int index = 0;
            while (index < eventStack.length && !CALL_EVENT.equals(eventStack[index].getMethodName())) index++;
            while (index < eventStack.length && isEventDispatch(eventStack[index])) index++;
            if (index >= eventStack.length) return null;
            return new Mark(Arrays.copyOfRange(eventStack, index, eventStack.length));
        }

        private static boolean isEventDispatch(StackTraceElement frame) {
            return CALL_EVENT.equals(frame.getMethodName()) || FIRE_EVENT.equals(frame.getMethodName());
        }

        private boolean encloses(StackTraceElement[] frames) {
            int offset = frames.length - caller.length;
            if (offset <= 0 || !sameMethod(frames[offset], caller[0])) return false;
            for (int index = 1; index < caller.length; index++) {
                if (!frames[offset + index].equals(caller[index])) return false;
            }
            return true;
        }

        private static boolean sameMethod(StackTraceElement frame, StackTraceElement other) {
            return frame.getClassName().equals(other.getClassName()) && frame.getMethodName().equals(other.getMethodName());
        }
    }
}
