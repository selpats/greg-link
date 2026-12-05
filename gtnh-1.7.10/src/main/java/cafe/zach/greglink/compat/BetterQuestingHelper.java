package cafe.zach.greglink.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.util.StatCollector;

import cpw.mods.fml.common.Loader;

public class BetterQuestingHelper {

    private static final Pattern SHARE_PATTERN = Pattern
        .compile("betterquesting\\.msg\\.sharequest:([A-Za-z0-9_=-]++)");
    private static final Pattern FORMATTING_PATTERN = Pattern.compile("(?i)\\u00a7[0-9a-fk-or]");
    private static volatile Boolean bqAvailable = null;
    private static volatile boolean reflectionInitialized = false;
    private static Object qdbInstance;
    private static Method qdbGetMethod;
    private static Method translateQuestNameMethod;
    private static Object nativePropsName;
    private static Object nativePropsSilent;
    private static Object nativePropsLogicTask;
    private static Method iquestGetPropertyMethod;
    private static Method iquestGetTasksMethod;

    public static String formatQuestShare(String message) {
        if (message == null || !message.contains("betterquesting.msg.sharequest:")) {
            return message;
        }

        try {
            Matcher matcher = SHARE_PATTERN.matcher(message);
            StringBuffer sb = null;
            while (matcher.find()) {
                if (sb == null) {
                    sb = new StringBuffer(message.length() + 16);
                }
                String rawId = matcher.group(1);
                UUID questId = decodeUuid(rawId);
                String questName = null;
                if (questId != null) {
                    questName = getQuestName(questId);
                }

                String replacement;
                String cleanName = cleanFormatting(questName);
                if (!cleanName.isEmpty()) {
                    replacement = "[Quest: " + cleanName + "]";
                } else if (questId != null && questId.getMostSignificantBits() == 0L) {
                    replacement = "[Quest: #" + questId.getLeastSignificantBits() + "]";
                } else {
                    replacement = "[Quest: #" + rawId + "]";
                }

                matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
            }
            if (sb == null) {
                return message;
            }
            matcher.appendTail(sb);
            return sb.toString();
        } catch (Throwable t) {
            return message;
        }
    }

    public static UUID decodeUuid(String string) {
        if (string == null || string.isEmpty()) return null;

        try {
            byte[] bytes = Base64.getUrlDecoder()
                .decode(string);
            if (bytes.length != 16) return null;
            ByteBuffer bb = ByteBuffer.wrap(bytes);
            return new UUID(bb.getLong(), bb.getLong());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static synchronized void initReflection() {
        if (reflectionInitialized) return;
        try {
            Class<?> qdbClass = Class.forName("betterquesting.questing.QuestDatabase");
            Field instanceField = qdbClass.getField("INSTANCE");
            qdbInstance = instanceField.get(null);
            try {
                qdbGetMethod = qdbClass.getMethod("get", UUID.class);
            } catch (NoSuchMethodException e) {
                qdbGetMethod = qdbClass.getMethod("get", Object.class);
            }

            Class<?> iquestClass = Class.forName("betterquesting.api.questing.IQuest");
            try {
                iquestGetTasksMethod = iquestClass.getMethod("getTasks");
            } catch (Throwable ignored) {}
            try {
                Class<?> qtClass = Class.forName("betterquesting.api2.utils.QuestTranslation");
                translateQuestNameMethod = qtClass.getMethod("translateQuestName", UUID.class, iquestClass);
            } catch (Throwable ignored) {}

            try {
                Class<?> npClass = Class.forName("betterquesting.api.properties.NativeProps");
                Field nameField = npClass.getField("NAME");
                nativePropsName = nameField.get(null);
                try {
                    Field silentField = npClass.getField("SILENT");
                    nativePropsSilent = silentField.get(null);
                } catch (Throwable ignored) {}
                try {
                    Field logicTaskField = npClass.getField("LOGIC_TASK");
                    nativePropsLogicTask = logicTaskField.get(null);
                } catch (Throwable ignored) {}
                Class<?> propTypeClass = Class.forName("betterquesting.api.properties.IPropertyType");
                iquestGetPropertyMethod = iquestClass.getMethod("getProperty", propTypeClass);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {} finally {
            reflectionInitialized = true;
        }
    }

    public static String getQuestName(UUID questId) {
        if (questId == null) return null;

        if (bqAvailable == null) {
            try {
                bqAvailable = Loader.isModLoaded("betterquesting");
            } catch (Throwable t) {
                bqAvailable = false;
            }
        }
        if (!bqAvailable) return null;

        if (!reflectionInitialized) {
            initReflection();
        }
        if (qdbInstance == null || qdbGetMethod == null) return null;

        try {
            Object quest = qdbGetMethod.invoke(qdbInstance, questId);
            if (quest == null) return null;

            if (translateQuestNameMethod != null) {
                try {
                    String translated = (String) translateQuestNameMethod.invoke(null, questId, quest);
                    if (translated != null && !translated.trim()
                        .isEmpty()) {
                        return translated;
                    }
                } catch (Throwable ignored) {}
            }

            if (iquestGetPropertyMethod != null && nativePropsName != null) {
                try {
                    String rawName = (String) iquestGetPropertyMethod.invoke(quest, nativePropsName);
                    if (rawName != null && !rawName.trim()
                        .isEmpty()) {
                        return StatCollector.translateToLocal(rawName);
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}

        return null;
    }

    public static boolean isSilentQuest(UUID questId) {
        if (questId == null) return false;
        if (bqAvailable == null) {
            try {
                bqAvailable = Loader.isModLoaded("betterquesting");
            } catch (Throwable t) {
                bqAvailable = false;
            }
        }
        if (!bqAvailable) return false;
        if (!reflectionInitialized) {
            initReflection();
        }
        if (qdbInstance == null || qdbGetMethod == null
            || iquestGetPropertyMethod == null
            || nativePropsSilent == null) {
            return false;
        }
        try {
            Object quest = qdbGetMethod.invoke(qdbInstance, questId);
            if (quest == null) return false;
            Object silent = iquestGetPropertyMethod.invoke(quest, nativePropsSilent);
            return Boolean.TRUE.equals(silent);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Returns descriptions for tasks that participate in quest completion logic. */
    public static List<String> getRequiredTaskDescriptions(UUID questId, UUID playerId) {
        List<String> descriptions = new ArrayList<String>();
        if (questId == null || playerId == null) return descriptions;
        if (bqAvailable == null) {
            try {
                bqAvailable = Loader.isModLoaded("betterquesting");
            } catch (Throwable t) {
                bqAvailable = false;
            }
        }
        if (!bqAvailable) return descriptions;
        if (!reflectionInitialized) initReflection();
        if (qdbInstance == null || qdbGetMethod == null || iquestGetTasksMethod == null) return descriptions;

        try {
            Object quest = qdbGetMethod.invoke(qdbInstance, questId);
            if (quest == null) return descriptions;
            boolean taskLogicOr = isTaskLogicOr(quest);
            Object database = iquestGetTasksMethod.invoke(quest);
            if (database == null) return descriptions;
            Object entries = database.getClass()
                .getMethod("getEntries")
                .invoke(database);
            if (!(entries instanceof Iterable<?>)) return descriptions;

            for (Object entry : (Iterable<?>) entries) {
                try {
                    if (entry == null) continue;
                    Object task = entry.getClass()
                        .getMethod("getValue")
                        .invoke(entry);
                    if (task == null) continue;
                    Method ignoredMethod = task.getClass()
                        .getMethod("ignored", UUID.class);
                    if (Boolean.TRUE.equals(ignoredMethod.invoke(task, playerId))) continue;
                    if (taskLogicOr) {
                        Method completeMethod = task.getClass()
                            .getMethod("isComplete", UUID.class);
                        if (!Boolean.TRUE.equals(completeMethod.invoke(task, playerId))) continue;
                    }

                    String description = describeTask(task);
                    if (!description.isEmpty()) descriptions.add(description);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return descriptions;
    }

    private static boolean isTaskLogicOr(Object quest) {
        if (iquestGetPropertyMethod == null || nativePropsLogicTask == null) return false;
        try {
            Object logic = iquestGetPropertyMethod.invoke(quest, nativePropsLogicTask);
            return logic != null && "OR".equals(logic.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String describeTask(Object task) {
        StringBuilder result = new StringBuilder();
        boolean hasRequiredItems = false;
        boolean hasRequiredFluids = false;
        try {
            String key = (String) task.getClass()
                .getMethod("getUnlocalisedName")
                .invoke(task);
            if (key != null && !key.trim()
                .isEmpty()) {
                String translated = StatCollector.translateToLocal(key);
                result.append(cleanFormatting(translated == null || translated.equals(key) ? key : translated));
            }
        } catch (Throwable ignored) {}

        // Standard item tasks expose their required BigItemStack list. This gives a useful
        // summary with quantities without linking GregLink's compile classpath to BQ task types.
        try {
            Field requiredItems = task.getClass()
                .getField("requiredItems");
            Object value = requiredItems.get(task);
            if (value instanceof Iterable<?>) {
                List<String> items = new ArrayList<String>();
                String separator = ", ";
                try {
                    if (task.getClass()
                        .getField("requireOnlyOneItem")
                        .getBoolean(task)) {
                        separator = " OR ";
                    }
                } catch (Throwable ignored) {}
                for (Object bigStack : (Iterable<?>) value) {
                    if (bigStack == null) continue;
                    Object stack = bigStack.getClass()
                        .getMethod("getBaseStack")
                        .invoke(bigStack);
                    if (stack == null) continue;
                    String itemName = (String) stack.getClass()
                        .getMethod("getDisplayName")
                        .invoke(stack);
                    Field sizeField = bigStack.getClass()
                        .getField("stackSize");
                    int size = sizeField.getInt(bigStack);
                    items.add(cleanFormatting(itemName) + " × " + size);
                }
                if (!items.isEmpty()) {
                    hasRequiredItems = true;
                    if (result.length() > 0) result.append(": ");
                    result.append(join(items, separator));
                }
            }
        } catch (Throwable ignored) {}

        try {
            Field requiredFluids = task.getClass()
                .getField("requiredFluids");
            Object value = requiredFluids.get(task);
            if (value instanceof Iterable<?>) {
                List<String> fluids = new ArrayList<String>();
                for (Object fluid : (Iterable<?>) value) {
                    if (fluid == null) continue;
                    String fluidName = (String) fluid.getClass()
                        .getMethod("getLocalizedName")
                        .invoke(fluid);
                    Field amountField = fluid.getClass()
                        .getField("amount");
                    int amount = amountField.getInt(fluid);
                    fluids.add(cleanFormatting(fluidName) + " × " + amount + "mB");
                }
                if (!fluids.isEmpty()) {
                    hasRequiredFluids = true;
                    if (result.length() > 0) result.append(": ");
                    result.append(join(fluids, ", "));
                }
            }
        } catch (Throwable ignored) {}

        if (!hasRequiredItems && !hasRequiredFluids) {
            try {
                Object texts = task.getClass()
                    .getMethod("getTextsForSearch")
                    .invoke(task);
                if (texts instanceof Collection<?>) {
                    List<String> values = new ArrayList<String>();
                    for (Object text : (Collection<?>) texts) {
                        if (text instanceof String && !((String) text).trim()
                            .isEmpty()) {
                            values.add(cleanFormatting((String) text));
                        }
                    }
                    if (!values.isEmpty()) {
                        if (result.length() > 0) result.append(": ");
                        result.append(join(values, ", "));
                    }
                }
            } catch (Throwable ignored) {}
        }
        return result.toString()
            .trim();
    }

    private static String join(List<String> values, String delimiter) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) result.append(delimiter);
            result.append(value);
        }
        return result.toString();
    }

    public static String cleanFormatting(String text) {
        if (text == null || text.isEmpty()) return "";
        if (text.indexOf('\u00a7') == -1) return text.trim();
        return FORMATTING_PATTERN.matcher(text)
            .replaceAll("")
            .trim();
    }
}
