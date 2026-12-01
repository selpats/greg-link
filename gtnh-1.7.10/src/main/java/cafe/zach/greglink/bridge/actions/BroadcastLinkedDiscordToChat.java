package cafe.zach.greglink.bridge.actions;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.S29PacketSoundEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.util.FakePlayer;

import cafe.zach.discord.api.action.IDiscordAction;
import cafe.zach.discord.api.action.context.DiscordContext;
import cafe.zach.discord.api.action.format.MessageFormatter;
import cafe.zach.discord.api.config.ChannelFilters;
import cafe.zach.discord.api.config.ChannelMapping;
import cafe.zach.discord.api.config.ConfigHandler;
import cafe.zach.greglink.config.GregLinkConfig;
import cafe.zach.greglink.links.AccountLinkManager;

public final class BroadcastLinkedDiscordToChat {

    private static final float PING_VOLUME = 0.7F;
    private static final float PING_PITCH = 1.0F;

    private BroadcastLinkedDiscordToChat() {}

    public static IDiscordAction create() {
        return context -> {
            ConfigHandler config = ConfigHandler.getInstance();
            if (config == null || context == null) return;

            boolean matched = false;
            for (ChannelMapping mapping : config.getListenChannels()) {
                if (!mapping.discordChannelId.equals(context.channelId)) continue;

                ChannelFilters filters = mapping.filters;
                if (filters.ignoreBots && context.isBot) continue;

                matched = true;
                break;
            }
            if (!matched) return;

            MinecraftServer server = MinecraftServer.getServer();
            if (server == null) return;
            ServerConfigurationManager configManager = server.getConfigurationManager();
            if (configManager == null) return;

            String plainMessage = MessageFormatter.formatDiscordMessage(context);
            Set<UUID> pingedUuids = resolveTargetPlayers(context, configManager);

            if (pingedUuids.isEmpty()) {
                configManager.sendChatMsg(new ChatComponentText(plainMessage));
                return;
            }

            // Log plain message to server console
            server.addChatMessage(new ChatComponentText(plainMessage));

            String highlightedMessage = EnumChatFormatting.GOLD + plainMessage;
            List<?> players = configManager.playerEntityList;
            if (players == null) return;

            GregLinkConfig glConfig = GregLinkConfig.get();
            String pingSound = glConfig != null && glConfig.mentionSound != null ? glConfig.mentionSound.trim()
                : "note.pling";

            for (Object obj : players) {
                if (!(obj instanceof EntityPlayerMP)) continue;
                EntityPlayerMP player = (EntityPlayerMP) obj;
                if (player instanceof FakePlayer) continue;

                if (pingedUuids.contains(player.getUniqueID())) {
                    player.addChatMessage(new ChatComponentText(highlightedMessage));
                    if (!pingSound.isEmpty() && player.playerNetServerHandler != null) {
                        player.playerNetServerHandler.sendPacket(
                            new S29PacketSoundEffect(
                                pingSound,
                                player.posX,
                                player.posY,
                                player.posZ,
                                PING_VOLUME,
                                PING_PITCH));
                    }
                } else {
                    player.addChatMessage(new ChatComponentText(plainMessage));
                }
            }
        };
    }

    private static Set<UUID> resolveTargetPlayers(DiscordContext context, ServerConfigurationManager configManager) {
        Set<UUID> targets = new HashSet<UUID>();
        if (!AccountLinkManager.isMentionsEnabled() || context.isBot) {
            return targets;
        }

        UUID selfMinecraftUuid = context.userId != null
            ? AccountLinkManager.findMinecraftUuidByDiscordId(context.userId)
            : null;

        if (context.mentionedUserIds != null) {
            for (String mentionedId : context.mentionedUserIds) {
                if (mentionedId == null || mentionedId.equals(context.userId)) continue;
                UUID mcUuid = AccountLinkManager.findMinecraftUuidByDiscordId(mentionedId);
                if (mcUuid != null && !mcUuid.equals(selfMinecraftUuid)) {
                    targets.add(mcUuid);
                }
            }
        }

        if (context.replyToUserId != null && !context.replyToUserId.equals(context.userId)) {
            UUID replyUuid = AccountLinkManager.findMinecraftUuidByDiscordId(context.replyToUserId);
            if (replyUuid != null && !replyUuid.equals(selfMinecraftUuid)) {
                targets.add(replyUuid);
            }
        }

        // Also ping if replying directly to a Minecraft player's relayed chat message
        if (context.replyTo != null && !context.replyTo.isEmpty() && configManager.playerEntityList != null) {
            List<?> players = configManager.playerEntityList;
            for (Object obj : players) {
                if (!(obj instanceof EntityPlayerMP)) continue;
                EntityPlayerMP player = (EntityPlayerMP) obj;
                if (player instanceof FakePlayer) continue;
                if (context.replyTo.equalsIgnoreCase(player.getCommandSenderName()) && !player.getUniqueID()
                    .equals(selfMinecraftUuid)) {
                    targets.add(player.getUniqueID());
                }
            }
        }

        return targets;
    }
}
