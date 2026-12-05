package cafe.zach.greglink.bridge.events.server;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.stats.Achievement;
import net.minecraft.stats.StatisticsFile;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.AchievementEvent;

import cafe.zach.discord.api.action.context.MinecraftContext;
import cafe.zach.discord.api.action.registry.ActionRegistry;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public class AchievementHandler {

    private static Field statsField;
    private static volatile boolean statsFieldResolved = false;
    private static volatile Map<String, String> fallbackLang;
    private static volatile Achievement galaxySpaceStationAchievement;
    private static volatile boolean galaxySpaceStationAchievementResolved;

    private static boolean isRepeatedGalaxySpaceStationAchievement(Achievement achievement) {
        if (!galaxySpaceStationAchievementResolved) {
            synchronized (AchievementHandler.class) {
                if (!galaxySpaceStationAchievementResolved) {
                    try {
                        Class<?> achievementListClass = Class.forName("galaxyspace.core.achievement.AchievementList");
                        Field achievementField = achievementListClass.getField("SpaceStation");
                        galaxySpaceStationAchievement = (Achievement) achievementField.get(null);
                    } catch (Throwable ignored) {}
                    galaxySpaceStationAchievementResolved = true;
                }
            }
        }
        return galaxySpaceStationAchievement != null && achievement == galaxySpaceStationAchievement;
    }

    private static StatisticsFile getStatsFile(EntityPlayerMP player) {
        try {
            return player.func_147099_x();
        } catch (Throwable ignored) {
            try {
                if (!statsFieldResolved) {
                    Field f = EntityPlayerMP.class.getDeclaredField("field_147103_bO");
                    f.setAccessible(true);
                    statsField = f;
                    statsFieldResolved = true;
                }
                if (statsField != null) {
                    return (StatisticsFile) statsField.get(player);
                }
            } catch (Throwable ignored2) {
                statsFieldResolved = true;
            }
            return null;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onAchievement(AchievementEvent event) {
        if (!(event.entityPlayer instanceof EntityPlayerMP)) return;
        if (event.entityPlayer instanceof FakePlayer) return;

        EntityPlayerMP player = (EntityPlayerMP) event.entityPlayer;
        if (player.playerNetServerHandler == null || player.worldObj == null || player.worldObj.provider == null) {
            return;
        }

        Achievement achievement = event.achievement;
        if (achievement == null) return;
        if (isRepeatedGalaxySpaceStationAchievement(achievement)) return;

        StatisticsFile stats = getStatsFile(player);
        if (stats == null) return;

        // Fast O(1) check first: skip if already unlocked
        if (stats.hasAchievementUnlocked(achievement)) return;

        // Only fire if the player can actually unlock this achievement
        if (!stats.canUnlockAchievement(achievement)) return;

        String username = player.getCommandSenderName();
        String uuid = player.getUniqueID()
            .toString();
        String achievementName = resolveAchievementName(achievement);
        String worldName = player.worldObj.getWorldInfo()
            .getWorldName();
        String dimensionId = String.valueOf(player.worldObj.provider.dimensionId);

        ActionRegistry.fireMinecraft(
            ActionRegistry.ON_MINECRAFT_ACHIEVEMENT,
            MinecraftContext.forAchievement(username, uuid, achievementName, worldName, dimensionId));
    }

    private static String resolveAchievementName(Achievement achievement) {
        String raw = achievement.func_150951_e()
            .getUnformattedText();
        if (raw == null || raw.isEmpty()) return raw;

        Map<String, String> extra = getFallbackLang();
        String translated = extra.get(raw);
        if (translated != null && !translated.isEmpty()) {
            return translated;
        }
        return raw;
    }

    private static Map<String, String> getFallbackLang() {
        Map<String, String> map = fallbackLang;
        if (map != null) return map;

        synchronized (AchievementHandler.class) {
            if (fallbackLang != null) return fallbackLang;
            Map<String, String> loaded = new HashMap<String, String>();
            try {
                File langFile = new File(
                    Loader.instance()
                        .getConfigDir(),
                    "amazingtrophies" + File.separatorChar + "lang" + File.separatorChar + "en_US.lang");
                if (langFile.isFile()) {
                    try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(Files.newInputStream(langFile.toPath()), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            String trimmed = line.trim();
                            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                            int eq = trimmed.indexOf('=');
                            if (eq > 0 && eq + 1 < trimmed.length()) {
                                String key = trimmed.substring(0, eq)
                                    .trim();
                                String value = trimmed.substring(eq + 1)
                                    .trim();
                                if (!key.isEmpty() && !value.isEmpty()) {
                                    loaded.put(key, value);
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
            fallbackLang = loaded.isEmpty() ? Collections.<String, String>emptyMap() : loaded;
            return fallbackLang;
        }
    }
}
