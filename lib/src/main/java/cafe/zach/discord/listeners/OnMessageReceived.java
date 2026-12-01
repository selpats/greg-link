package cafe.zach.discord.listeners;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.sticker.StickerItem;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import org.jetbrains.annotations.NotNull;

import cafe.zach.discord.api.action.context.DiscordContext;
import cafe.zach.discord.api.action.format.EmbedColors;
import cafe.zach.discord.api.action.registry.ActionRegistry;

public class OnMessageReceived extends ListenerAdapter {

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event) {
        User selfUser = event.getJDA()
            .getSelfUser();
        if (
            event.getAuthor()
                .equals(selfUser)
        ) return;

        Message message = event.getMessage();
        if (!event.isFromGuild()) {
            if (!event.isFromType(ChannelType.PRIVATE)) return;

            DiscordContext context = DiscordContext.forDirectMessage(
                event.getAuthor()
                    .getName(),
                event.getAuthor()
                    .getId(),
                message.getContentDisplay(),
                event.getChannel()
                    .getId(),
                message.getId(),
                event.getAuthor()
                    .isBot());
            ActionRegistry.fireDiscord(ActionRegistry.ON_DISCORD_DIRECT_MESSAGE, context);
            return;
        }

        String content = message.getContentDisplay();

        List<StickerItem> stickers = message.getStickers();
        if (stickers != null && !stickers.isEmpty()) {
            StringBuilder stickerText = new StringBuilder();
            for (StickerItem sticker : stickers) {
                String name = sticker.getName();
                if (
                    name != null && !name.trim()
                        .isEmpty()
                ) {
                    if (stickerText.length() > 0) {
                        stickerText.append(" ");
                    }
                    stickerText.append(":")
                        .append(name.trim())
                        .append(":");
                }
            }
            if (stickerText.length() > 0) {
                if (
                    content == null || content.trim()
                        .isEmpty()
                ) {
                    content = stickerText.toString();
                } else {
                    content = content + " " + stickerText.toString();
                }
            }
        }

        List<Message.Attachment> attachments = message.getAttachments();
        if (attachments != null && !attachments.isEmpty()) {
            String attachmentTag = attachments.size() > 1 ? "[attachments]" : "[attachment]";
            if (
                content == null || content.trim()
                    .isEmpty()
            ) {
                content = attachmentTag;
            } else {
                content = content + " " + attachmentTag;
            }
        }

        Message referenced = message.getReferencedMessage();
        String replyTo = resolveReplyTarget(referenced, selfUser);
        String replyToUserId = resolveReplyAuthorId(referenced, selfUser);
        List<String> mentionedUserIds = extractMentionedUserIds(message);

        DiscordContext context = DiscordContext.forMessage(
            event.getAuthor()
                .getName(),
            replyTo,
            replyToUserId,
            content,
            event.getChannel()
                .getId(),
            event.getGuild()
                .getId(),
            event.getAuthor()
                .getId(),
            message.getId(),
            mentionedUserIds,
            event.getAuthor()
                .isBot());

        ActionRegistry.fireDiscord(ActionRegistry.ON_DISCORD_MESSAGE, context);
    }

    private static String resolveReplyAuthorId(Message referenced, User selfUser) {
        if (referenced == null) return null;
        User refAuthor = referenced.getAuthor();
        if (refAuthor == null || refAuthor.equals(selfUser)) return null;
        return refAuthor.getId();
    }

    private static List<String> extractMentionedUserIds(Message message) {
        List<User> users = message.getMentions()
            .getUsers();
        if (users == null || users.isEmpty()) return Collections.emptyList();
        List<String> ids = new ArrayList<>(users.size());
        for (User user : users) {
            if (user != null) {
                ids.add(user.getId());
            }
        }
        return ids;
    }

    private static String resolveReplyTarget(Message referenced, User selfUser) {
        if (referenced == null) return null;

        User refAuthor = referenced.getAuthor();
        if (refAuthor == null) return null;

        if (!refAuthor.equals(selfUser)) {
            return refAuthor.getName();
        }

        // Plain-text relayed player chat: "**Username** » message"
        String raw = referenced.getContentRaw();
        if (raw != null && raw.startsWith("**")) {
            int separatorIdx = raw.indexOf("** » ");
            if (separatorIdx > 2) {
                String playerName = raw.substring(2, separatorIdx)
                    .trim();
                if (!playerName.isEmpty() && playerName.indexOf('\n') == -1) {
                    return playerName;
                }
            }
        }

        // Embed relayed player chat (uses EmbedColors.CHAT and sets Author to player username)
        List<MessageEmbed> embeds = referenced.getEmbeds();
        if (embeds != null && !embeds.isEmpty()) {
            MessageEmbed embed = embeds.get(0);
            if (embed.getColorRaw() == EmbedColors.CHAT && embed.getAuthor() != null) {
                String authorName = embed.getAuthor()
                    .getName();
                if (
                    authorName != null && !authorName.trim()
                        .isEmpty()
                ) {
                    return authorName.trim();
                }
            }
        }

        // All other bot messages (death, join/leave, achievement, server status, etc.)
        return "GregLink";
    }
}
