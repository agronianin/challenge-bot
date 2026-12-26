package su.msk.nlx2.challengebot.service.bot.update;

import com.pengrad.telegrambot.model.Message;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.model.request.ReplyKeyboardRemove;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.UserReminder;
import su.msk.nlx2.challengebot.model.bot.AdminChallengeView;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeAdminService;
import su.msk.nlx2.challengebot.service.ChallengeParticipationService;
import su.msk.nlx2.challengebot.service.UserReminderService;
import su.msk.nlx2.challengebot.service.bot.FirstAdminInvite;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.catalog.CatalogScreen;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogEditor;
import su.msk.nlx2.challengebot.service.bot.context.BotRequestContextResolver;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.conversation.MenuDialog;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerProvider;
import su.msk.nlx2.challengebot.service.bot.message.user.UserAwaitMaxPullUpsMessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.user.UserAwaitMaxPushUpsMessageHandler;

@Service
@RequiredArgsConstructor
public class PrivateChatUpdateHandler {
    private final MessageSender messageSender;
    private final CatalogScreen catalogScreen;
    private final ExerciseCatalogEditor exerciseCatalogEditor;
    private final FirstAdminInvite firstAdminInvite;
    private final BotMessages botMessages;
    private final UserReminderService userReminderService;
    private final UserKeyboardFactory userKeyboardFactory;
    private final AdminKeyboardFactory adminKeyboardFactory;
    private final ConversationService conversationService;
    private final MenuDialog menuDialog;
    private final ChallengeAdminService challengeAdminService;
    private final ChallengeParticipationService challengeParticipationService;
    private final MessageHandlerProvider messageHandlerProvider;
    private final BotRequestContextResolver botRequestContextResolver;
    private final UserAwaitMaxPullUpsMessageHandler pullUpsHandler;
    private final UserAwaitMaxPushUpsMessageHandler pushUpsHandler;

    public void handle(Message message, TgUser user) {
        long privateChatId = message.chat().id();
        ConversationSession session = conversationService.find(user.getTgId()).orElse(null);
        if (botRequestContextResolver.isCancel(message, adminKeyboardFactory.cancelLabel(user.getLocale()))) {
            if (session != null && session.getReviewEdit() != null) {
                exerciseCatalogEditor.close(privateChatId);
                return;
            }
            closeDialog(privateChatId, user, "common.action_cancelled");
            return;
        }
        boolean setup = FirstAdminInvite.isCommand(message.text());
        if (setup) {
            String key = firstAdminInvite.claim(message, user) ? "admin.invite.claimed" : "admin.invite.unavailable";
            messageSender.sendText(privateChatId, botMessages.text(user.getLocale(), key));
        }
        if (setup || "/start".equals(message.text())) {
            if (session != null && session.getStep().usesReplyKeyboard()) {
                messageSender.sendText(privateChatId, botMessages.text(user.getLocale(), "common.action_cancelled"), new ReplyKeyboardRemove());
            }
            closeCatalog(privateChatId, null);
            conversationService.clear(user.getTgId());
            session = null;
        }
        if (session != null) {
            if (session.getStep().requiresAdmin() && !user.isAdmin()) {
                closeDialog(privateChatId, user, "menu.admin.unavailable");
                return;
            }
            handleConversationMessage(message, user, session);
            return;
        }
        if (user.getMaxPullUps() == null) {
            pullUpsHandler.start(privateChatId, null, user.getLocale(), true);
            return;
        }
        if (user.getMaxPushUps() == null) {
            startSetMaxPushUps(privateChatId, null, user);
            return;
        }
        if (message.text() == null) {
            return;
        }
        closeCatalog(privateChatId, null);
        showMainMenu(privateChatId, null, user);
    }

    public void showUserReminders(long chatId, Integer messageId, TgUser user, String result) {
        Locale locale = user.getLocale();
        List<UserReminder> reminders = userReminderService.findByTgUserId(user.getTgId());
        if (reminders.isEmpty()) {
            showInlineMenu(chatId, messageId, withResult(botMessages.text(locale, "user.reminder.list.empty"), result), mainMenuKeyboard(user));
            return;
        }
        StringBuilder text = new StringBuilder(botMessages.text(locale, "user.reminder.list.title")).append('\n');
        for (int i = 0; i < reminders.size(); i++) {
            text.append(i + 1).append(". ").append(UserKeyboardFactory.formatReminder(reminders.get(i))).append('\n');
        }
        text.append('\n').append(botMessages.text(locale, "user.reminder.list.delete_hint"));
        showInlineMenu(chatId, messageId, withResult(text.toString(), result), userKeyboardFactory.remindersKeyboard(locale, reminders));
    }

    public void showMainMenu(long chatId, Integer messageId, TgUser user) {
        showMainMenu(chatId, messageId, user, null);
    }

    public void showMainMenu(long chatId, Integer messageId, TgUser user, String result) {
        showInlineMenu(chatId, messageId, withResult(botMessages.text(user.getLocale(), "menu.main"), result), mainMenuKeyboard(user));
    }

    public void showJoinResult(TgUser user, String result) {
        // Вступление из группы не должно сбросить ввод, уже открытый в личке.
        if (conversationService.find(user.getTgId()).isPresent()) {
            messageSender.sendText(user.getTgId(), result);
            return;
        }
        showMainMenu(user.getTgId(), null, user, result);
    }

    public boolean awaitingReply(TgUser user) {
        return conversationService.find(user.getTgId()).map(session -> session.getStep().usesReplyKeyboard()).orElse(false);
    }

    public void startSetMaxPullUps(long chatId, Integer messageId, TgUser user) {
        pullUpsHandler.start(chatId, messageId, user.getLocale(), false);
    }

    public void startSetMaxPushUps(long chatId, Integer messageId, TgUser user) {
        pushUpsHandler.start(chatId, messageId, user.getLocale());
    }

    public void startAddReminder(long chatId, Integer messageId, TgUser user) {
        menuDialog.begin(
                chatId,
                messageId,
                user.getLocale(),
                ConversationStep.AWAIT_REMINDER_TIME,
                botMessages.text(user.getLocale(), "user.reminder.ask_time"),
                adminKeyboardFactory.cancelOnly(user.getLocale())
        );
    }

    public void showLocaleSelection(long chatId, Integer messageId, TgUser user) {
        Locale locale = user.getLocale();
        showInlineMenu(chatId, messageId, botMessages.text(locale, "locale.choose"), userKeyboardFactory.languageKeyboard(locale));
    }

    public void giveUp(long chatId, Integer messageId, TgUser user) {
        int count = challengeParticipationService.giveUpActiveParticipations(user.getTgId());
        user.setActiveParticipant(false);
        String key = count > 0 ? "user.participation.give_up.success" : "user.participation.give_up.not_found";
        showMainMenu(chatId, messageId, user, botMessages.text(user.getLocale(), key));
    }

    public void showAdminSectionMenu(long chatId, Integer messageId, Locale locale) {
        showInlineMenu(chatId, messageId, botMessages.text(locale, "menu.admin.section"), adminKeyboardFactory.adminSectionMenu(locale));
    }

    public void showDeleteChallengeConfirmation(long chatId, Integer messageId, Locale locale, int challengeId) {
        showInlineMenu(
                chatId,
                messageId,
                botMessages.text(locale, "admin.challenge.delete.confirm", challengeId),
                adminKeyboardFactory.confirmDeleteChallengeKeyboard(locale, challengeId)
        );
    }

    public void showManageChallenges(long chatId, Integer messageId, TgUser user) {
        showManageChallenges(chatId, messageId, user, null);
    }

    public void showManageChallenges(long chatId, Integer messageId, TgUser user, String result) {
        Locale locale = user.getLocale();
        List<AdminChallengeView> challenges = challengeAdminService.findManageablePrograms(user);
        String text = challenges.isEmpty() ? botMessages.text(locale, "admin.challenge.list.empty") : buildManageChallengesText(challenges, locale);
        showInlineMenu(chatId, messageId, withResult(text, result), adminKeyboardFactory.manageChallengesKeyboard(locale, challenges));
    }

    private String withResult(String text, String result) {
        return result == null ? text : result + "\n\n" + text;
    }

    private void showInlineMenu(long chatId, Integer messageId, String text, InlineKeyboardMarkup keyboard) {
        if (messageId == null) {
            messageSender.sendText(chatId, text, keyboard);
            return;
        }
        if (!messageSender.editText(chatId, messageId, text, keyboard)
                && messageSender.sendTextWithResult(chatId, text, keyboard).messageId() != null
                && !messageSender.deleteMessage(chatId, messageId)) {
            messageSender.clearInlineKeyboard(chatId, messageId);
        }
    }

    void closeCatalog(long chatId, Integer keepMessageId) {
        exerciseCatalogEditor.close(chatId);
        catalogScreen.close(chatId, keepMessageId);
    }

    private String buildManageChallengesText(List<AdminChallengeView> challenges, Locale locale) {
        StringBuilder text = new StringBuilder(botMessages.text(locale, "admin.challenge.list.title")).append('\n').append('\n');
        for (AdminChallengeView challenge : challenges) {
            text.append('#').append(challenge.id()).append(" | ")
                    .append(BotMessages.escapeHtml(challenge.chatTitle())).append('\n')
                    .append(botMessages.text(
                            locale,
                            "admin.challenge.item_status",
                            botMessages.text(locale, "admin.challenge.status." + challenge.status().name().toLowerCase())
                    )).append('\n')
                    .append(botMessages.text(locale, "admin.challenge.item_start", challenge.startDate())).append('\n')
                    .append(botMessages.text(locale, "admin.challenge.item_post_time", challenge.postTime(), challenge.timezone())).append('\n')
                    .append(botMessages.text(locale, "admin.challenge.item_days_total", challenge.daysTotal())).append('\n')
                    .append(botMessages.text(locale, "admin.challenge.item_difficulty", challenge.difficulty())).append('\n')
                    .append('\n');
        }
        return text.toString().trim();
    }

    private void closeDialog(long chatId, TgUser user, String resultKey) {
        closeCatalog(chatId, null);
        conversationService.clear(user.getTgId());
        messageSender.sendText(chatId, botMessages.text(user.getLocale(), resultKey), new ReplyKeyboardRemove());
        if (user.hasTrainingMaxima()) {
            messageSender.sendText(chatId, botMessages.text(user.getLocale(), "menu.main"), mainMenuKeyboard(user));
        }
    }

    private void handleConversationMessage(Message message, TgUser user, ConversationSession session) {
        String text = message.text() == null ? null : message.text().trim();
        MessageHandlerContext handlerContext = new MessageHandlerContext(
                message.chat().id(),
                user.getTgId(),
                message,
                text,
                user.getLocale(),
                user.isAdmin(),
                user.isActiveParticipant()
        );
        messageHandlerProvider.handle(session.getStep(), handlerContext);
    }

    private InlineKeyboardMarkup mainMenuKeyboard(TgUser user) {
        return userKeyboardFactory.mainMenu(user.getLocale(), user.isAdmin(), user.isActiveParticipant());
    }
}
