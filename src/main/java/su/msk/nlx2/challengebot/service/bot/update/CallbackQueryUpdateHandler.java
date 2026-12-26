package su.msk.nlx2.challengebot.service.bot.update;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.CallbackQuery;
import com.pengrad.telegrambot.model.Chat;
import com.pengrad.telegrambot.model.message.MaybeInaccessibleMessage;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.request.AnswerCallbackQuery;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.bot.ChallengeJoinResult;
import su.msk.nlx2.challengebot.model.type.ChallengeJoinStatus;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeAdminService;
import su.msk.nlx2.challengebot.service.ChallengeParticipationService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.UserReminderService;
import su.msk.nlx2.challengebot.service.UserService;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.catalog.CatalogScreen;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogEditor;
import su.msk.nlx2.challengebot.service.bot.callback.admin.AdminMenuActionContext;
import su.msk.nlx2.challengebot.service.bot.callback.admin.AdminMenuActionHandlerProvider;
import su.msk.nlx2.challengebot.service.bot.callback.admin.ChallengeAdministrationActionHandler;
import su.msk.nlx2.challengebot.service.bot.callback.admin.ChallengeReviewActionHandler;
import su.msk.nlx2.challengebot.service.bot.callback.user.DayCompletionActionHandler;
import su.msk.nlx2.challengebot.service.bot.callback.user.ExerciseCatalogActionHandler;
import su.msk.nlx2.challengebot.service.bot.callback.user.ExerciseFeedbackActionHandler;
import su.msk.nlx2.challengebot.service.bot.callback.user.UserMenuActionContext;
import su.msk.nlx2.challengebot.service.bot.callback.user.UserMenuActionHandlerProvider;
import su.msk.nlx2.challengebot.service.bot.context.BotRequestContextResolver;
import su.msk.nlx2.challengebot.service.bot.keyboard.AdminKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ChallengeReviewKeyboard;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseCatalogKeyboardFactory;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseFeedbackKeyboard;
import su.msk.nlx2.challengebot.service.bot.keyboard.UserKeyboardFactory;

@Service
@RequiredArgsConstructor
@Slf4j
public class CallbackQueryUpdateHandler {
    private final TelegramBot bot;
    private final DayCompletionActionHandler dayCompletionActionHandler;
    private final BotMessages botMessages;
    private final UserService userService;
    private final UserReminderService userReminderService;
    private final ChallengeAdminService challengeAdminService;
    private final ExerciseCatalogEditor exerciseCatalogEditor;
    private final CatalogScreen catalogScreen;
    private final ChallengeParticipationService challengeParticipationService;
    private final DailyRunner dailyRunner;
    private final MessageSender messageSender;
    private final BotRequestContextResolver botRequestContextResolver;
    private final PrivateChatUpdateHandler privateChatUpdateHandler;
    private final UserMenuActionHandlerProvider userMenuActionHandlerProvider;
    private final AdminMenuActionHandlerProvider adminMenuActionHandlerProvider;
    private final ChallengeAdministrationActionHandler challengeAdministrationActionHandler;
    private final ChallengeReviewActionHandler challengeReviewActionHandler;
    private final ExerciseCatalogActionHandler exerciseCatalogActionHandler;
    private final ExerciseFeedbackActionHandler exerciseFeedbackActionHandler;

    public void handle(CallbackQuery callbackQuery) {
        TgUser user = botRequestContextResolver.resolve(callbackQuery).orElse(null);
        if (user == null || callbackQuery.data() == null) {
            return;
        }
        String data = callbackQuery.data();
        Long privateChatId = extractPrivateChatId(callbackQuery);
        boolean ownPrivateChat = privateChatId != null && privateChatId.equals(user.getTgId());
        boolean adminPrivateChat = ownPrivateChat && user.isAdmin();
        boolean catalogAction = data.startsWith(ExerciseCatalogKeyboardFactory.PREFIX) || data.startsWith("xed:");
        if (ownPrivateChat && (catalogAction || data.startsWith(ChallengeReviewKeyboard.PREFIX) && data.contains(":edit:"))
                && privateChatUpdateHandler.awaitingReply(user)) {
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "menu.awaiting_input")));
            return;
        }
        if (data.startsWith(ExerciseFeedbackKeyboard.PREFIX)) {
            if (ownPrivateChat) {
                exerciseFeedbackActionHandler.handle(callbackQuery, user);
            } else {
                bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
            }
            return;
        }
        if (data.startsWith("xed:")) {
            if (!adminPrivateChat) {
                rejectEditor(callbackQuery, user, ownPrivateChat);
                return;
            }
            Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
            boolean opensEditor = data.startsWith(ExerciseCatalogKeyboardFactory.EDIT_EXERCISE_PREFIX)
                    || data.startsWith(ExerciseCatalogKeyboardFactory.DELETE_EXERCISE_PREFIX);
            boolean current = opensEditor
                    ? catalogScreen.open(privateChatId, messageId)
                    : catalogScreen.isEditorMessage(privateChatId, messageId) && exerciseCatalogEditor.acceptsAction(privateChatId, data);
            if (current) {
                bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
                exerciseCatalogEditor.handle(privateChatId, user, data);
            } else {
                boolean active = catalogScreen.isEditorMessage(privateChatId, messageId) || catalogScreen.isCatalogMessage(privateChatId, messageId);
                rejectEditor(callbackQuery, user, !active);
            }
            return;
        }
        if (data.startsWith(ExerciseCatalogKeyboardFactory.PREFIX)) {
            if (ownPrivateChat) {
                Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
                boolean currentScreen = catalogScreen.open(privateChatId, messageId) || catalogScreen.isEditorMessage(privateChatId, messageId);
                if (!currentScreen && ExerciseCatalogKeyboardFactory.OPEN.equals(data)) {
                    exerciseCatalogEditor.close(privateChatId);
                    catalogScreen.close(privateChatId, null);
                    currentScreen = catalogScreen.open(privateChatId, messageId);
                }
                if (!currentScreen) {
                    bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "menu.expired")));
                    messageSender.clearInlineKeyboard(privateChatId, messageId);
                    return;
                }
                bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
                exerciseCatalogActionHandler.handle(privateChatId, user, data);
            } else {
                bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
            }
            return;
        }
        if (data.startsWith(ChallengeReviewKeyboard.PREFIX)) {
            if (adminPrivateChat) {
                challengeReviewActionHandler.handle(callbackQuery, user);
            } else {
                rejectEditor(callbackQuery, user, ownPrivateChat);
            }
            return;
        }
        boolean adminAction = adminMenuActionHandlerProvider.handles(data) || AdminKeyboardFactory.isChallengeManagementAction(data)
                || UserKeyboardFactory.USER_MENU_OPEN_ADMIN_SECTION_CALLBACK.equals(data);
        boolean userAction = userMenuActionHandlerProvider.handles(data) || data.startsWith(UserKeyboardFactory.SET_LOCALE_CALLBACK_PREFIX)
                || data.startsWith(UserKeyboardFactory.DELETE_REMINDER_CALLBACK_PREFIX);
        if (ownPrivateChat && (adminAction || userAction)) {
            Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
            if (privateChatUpdateHandler.awaitingReply(user)) {
                // Двойной клик или меню из истории не должны перезапускать уже начатый ввод.
                bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "menu.awaiting_input")));
                messageSender.clearInlineKeyboard(privateChatId, messageId);
                return;
            }
            // Сначала возвращаем управление карточке и снимаем запрос редактирования, затем начинаем новый диалог.
            privateChatUpdateHandler.closeCatalog(privateChatId, messageId);
        }
        if (ownPrivateChat && adminAction && !user.isAdmin()) {
            String text = botMessages.text(user.getLocale(), "menu.admin.unavailable");
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(text));
            privateChatUpdateHandler.showMainMenu(privateChatId, callbackQuery.maybeInaccessibleMessage().messageId(), user, text);
            return;
        }
        if (adminPrivateChat && data.startsWith(AdminKeyboardFactory.CHALLENGE_ADMIN_CALLBACK_PREFIX)) {
            challengeAdministrationActionHandler.handle(callbackQuery, user);
            return;
        }
        if (ownPrivateChat && userMenuActionHandlerProvider.handles(data)) {
            Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
            userMenuActionHandlerProvider.handle(data, new UserMenuActionContext(privateChatId, messageId, user));
            return;
        }
        if (adminPrivateChat && adminMenuActionHandlerProvider.handles(data)) {
            Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
            adminMenuActionHandlerProvider.handle(data, new AdminMenuActionContext(privateChatId, messageId, user));
            return;
        }
        if (ownPrivateChat && data.startsWith(UserKeyboardFactory.SET_LOCALE_CALLBACK_PREFIX)) {
            handleSetLocaleCallback(callbackQuery, user);
            return;
        }
        if (ownPrivateChat && data.startsWith(UserKeyboardFactory.DELETE_REMINDER_CALLBACK_PREFIX)) {
            handleDeleteReminderCallback(callbackQuery, user);
            return;
        }
        boolean undo = data.startsWith(ChallengeKeyboardFactory.UNDO_DAY_CALLBACK_PREFIX);
        if (undo || data.startsWith(ChallengeKeyboardFactory.COMPLETE_DAY_CALLBACK_PREFIX)) {
            if (ownPrivateChat) {
                dayCompletionActionHandler.handle(callbackQuery, user, undo);
            } else {
                bot.execute(new AnswerCallbackQuery(callbackQuery.id()));
            }
            return;
        }
        if (data.startsWith(ChallengeKeyboardFactory.JOIN_CHALLENGE_CALLBACK_PREFIX)) {
            handleJoinChallengeCallback(callbackQuery, user);
            return;
        }
        if (adminPrivateChat && data.startsWith(AdminKeyboardFactory.CHALLENGE_PAUSE_CALLBACK_PREFIX)) {
            handlePauseChallengeCallback(callbackQuery, user);
            return;
        }
        if (adminPrivateChat && data.startsWith(AdminKeyboardFactory.CHALLENGE_DELETE_CALLBACK_PREFIX)) {
            handleDeleteChallengeRequestCallback(callbackQuery, user);
            return;
        }
        if (adminPrivateChat && data.startsWith(AdminKeyboardFactory.CHALLENGE_DELETE_CONFIRM_CALLBACK_PREFIX)) {
            handleDeleteChallengeConfirmCallback(callbackQuery, user);
            return;
        }
        if (adminPrivateChat && data.startsWith(AdminKeyboardFactory.CHALLENGE_DELETE_CANCEL_CALLBACK_PREFIX)) {
            handleDeleteChallengeCancelCallback(callbackQuery, user);
            return;
        }
        if (adminPrivateChat && data.startsWith(AdminKeyboardFactory.CHALLENGE_REPUBLISH_LAST_DAY_CALLBACK_PREFIX)) {
            handleRepublishLastDayCallback(callbackQuery, user);
            return;
        }
        bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "menu.expired")));
        if (ownPrivateChat) {
            messageSender.clearInlineKeyboard(privateChatId, callbackQuery.maybeInaccessibleMessage().messageId());
        }
    }

    private void rejectEditor(CallbackQuery callback, TgUser user, boolean retire) {
        String key = user.isAdmin() ? "editor.expired" : "menu.admin.unavailable";
        bot.execute(new AnswerCallbackQuery(callback.id()).text(botMessages.text(user.getLocale(), key)));
        if (retire) {
            messageSender.clearInlineKeyboard(user.getTgId(), callback.maybeInaccessibleMessage().messageId());
        }
    }

    private void handleDeleteReminderCallback(CallbackQuery callbackQuery, TgUser user) {
        Long chatId = callbackQuery.maybeInaccessibleMessage().chat().id();
        Integer reminderId = parseId(callbackQuery.data(), UserKeyboardFactory.DELETE_REMINDER_CALLBACK_PREFIX);
        if (chatId == null || reminderId == null) {
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "user.reminder.delete_failed")));
            return;
        }
        boolean deleted = userReminderService.deleteReminder(user.getTgId(), reminderId);
        String text = deleted
                ? botMessages.text(user.getLocale(), "user.reminder.deleted")
                : botMessages.text(user.getLocale(), "user.reminder.not_found");
        bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(text));
        privateChatUpdateHandler.showUserReminders(chatId, callbackQuery.maybeInaccessibleMessage().messageId(), user, text);
    }

    private void handleJoinChallengeCallback(CallbackQuery callbackQuery, TgUser user) {
        Integer programId = parseId(callbackQuery.data(), ChallengeKeyboardFactory.JOIN_CHALLENGE_CALLBACK_PREFIX);
        if (programId == null) {
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "challenge.join.not_found")));
            return;
        }
        ChallengeJoinResult result = challengeParticipationService.join(user, programId);
        String key = switch (result.status()) {
            case SETUP_REQUIRED -> "challenge.join.training_setup_required";
            case PROGRAM_NOT_ACTIVE -> "challenge.join.not_active";
            case PROGRAM_NOT_FOUND -> "challenge.join.not_found";
            case SUCCESS -> "challenge.join.confirmed";
            case ALREADY_ACTIVE_PARTICIPATION -> "challenge.join.already_active_participation";
        };
        // Кнопка в группе нужна всем. Подтверждаем нажатие до потенциально долгой отправки видео в личный чат.
        String text = botMessages.text(user.getLocale(), key);
        bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(text));
        if (result.status() == ChallengeJoinStatus.SUCCESS || result.status() == ChallengeJoinStatus.ALREADY_ACTIVE_PARTICIPATION) {
            user.setActiveParticipant(true);
            if (result.status() == ChallengeJoinStatus.SUCCESS) {
                boolean sent = dailyRunner.sendCurrentPublishedDayToUser(programId, user, user.getLocale());
                text = botMessages.text(user.getLocale(), sent ? "challenge.join.success" : "challenge.join.success_no_published_day");
            }
            privateChatUpdateHandler.showJoinResult(user, text);
        }
    }

    private void handleSetLocaleCallback(CallbackQuery callbackQuery, TgUser user) {
        Long chatId = callbackQuery.maybeInaccessibleMessage().chat().id();
        String localeCode = parseLocaleCode(callbackQuery.data());
        if (chatId == null || localeCode == null) {
            bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "menu.expired")));
            return;
        }
        TgUser updatedUser = userService.setLocale(user.getTgId(), localeCode);
        Locale locale = botMessages.resolveLocale(updatedUser, callbackQuery.from().languageCode());
        updatedUser.setLocale(locale);
        updatedUser.setActiveParticipant(user.isActiveParticipant());
        String text = botMessages.text(locale, "locale.changed");
        bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(text));
        privateChatUpdateHandler.showMainMenu(chatId, callbackQuery.maybeInaccessibleMessage().messageId(), updatedUser, text);
    }

    private void handlePauseChallengeCallback(CallbackQuery callbackQuery, TgUser user) {
        Integer challengeId = parseId(callbackQuery.data(), AdminKeyboardFactory.CHALLENGE_PAUSE_CALLBACK_PREFIX);
        if (challengeId == null) {
            showChallengeResult(callbackQuery, user, botMessages.text(user.getLocale(), "admin.challenge.admin_unavailable"));
            return;
        }
        ProgramActionResult result = dailyRunner.pauseProgram(challengeId, user);
        String text = switch (result) {
            case SUCCESS -> botMessages.text(user.getLocale(), "admin.challenge.pause.success", challengeId);
            case NO_CHANGES -> botMessages.text(user.getLocale(), "admin.challenge.pause.already_paused", challengeId);
            case NOT_FOUND -> botMessages.text(user.getLocale(), "admin.challenge.pause.not_found", challengeId);
        };
        showChallengeResult(callbackQuery, user, text);
    }

    private void handleDeleteChallengeRequestCallback(CallbackQuery callbackQuery, TgUser user) {
        Integer challengeId = parseId(callbackQuery.data(), AdminKeyboardFactory.CHALLENGE_DELETE_CALLBACK_PREFIX);
        if (challengeId == null || !challengeAdminService.canManageProgram(challengeId, user)) {
            showChallengeResult(callbackQuery, user, botMessages.text(user.getLocale(), "admin.challenge.admin_unavailable"));
            return;
        }
        bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(botMessages.text(user.getLocale(), "admin.challenge.delete.confirm_callback")));
        Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
        privateChatUpdateHandler.showDeleteChallengeConfirmation(user.getTgId(), messageId, user.getLocale(), challengeId);
    }

    private void handleDeleteChallengeConfirmCallback(CallbackQuery callbackQuery, TgUser user) {
        Integer challengeId = parseId(callbackQuery.data(), AdminKeyboardFactory.CHALLENGE_DELETE_CONFIRM_CALLBACK_PREFIX);
        if (challengeId == null) {
            showChallengeResult(callbackQuery, user, botMessages.text(user.getLocale(), "admin.challenge.admin_unavailable"));
            return;
        }
        ProgramActionResult result = dailyRunner.deleteProgram(challengeId, user);
        String text = result == ProgramActionResult.SUCCESS
                ? botMessages.text(user.getLocale(), "admin.challenge.delete.success", challengeId)
                : botMessages.text(user.getLocale(), "admin.challenge.delete.not_found", challengeId);
        showChallengeResult(callbackQuery, user, text);
    }

    private void handleDeleteChallengeCancelCallback(CallbackQuery callbackQuery, TgUser user) {
        showChallengeResult(callbackQuery, user, botMessages.text(user.getLocale(), "common.action_cancelled"));
    }

    private void handleRepublishLastDayCallback(CallbackQuery callbackQuery, TgUser user) {
        Integer challengeId = parseId(callbackQuery.data(), AdminKeyboardFactory.CHALLENGE_REPUBLISH_LAST_DAY_CALLBACK_PREFIX);
        if (challengeId == null) {
            showChallengeResult(callbackQuery, user, botMessages.text(user.getLocale(), "admin.challenge.admin_unavailable"));
            return;
        }
        Integer messageId = callbackQuery.maybeInaccessibleMessage().messageId();
        String pending = botMessages.text(user.getLocale(), "admin.challenge.republish.started", challengeId);
        bot.execute(new AnswerCallbackQuery(callbackQuery.id()).text(pending));
        messageSender.editText(user.getTgId(), messageId, pending, new InlineKeyboardMarkup());
        String key;
        try {
            key = switch (dailyRunner.republishLastPublishedDay(challengeId, user)) {
                case SUCCESS -> "admin.challenge.republish.success";
                case NO_CHANGES -> "admin.challenge.republish.no_published_day";
                case NOT_FOUND -> "admin.challenge.republish.not_found";
            };
        } catch (RuntimeException exception) {
            log.warn("Republishing failed for program {} ({})", challengeId, exception.getClass().getSimpleName());
            key = "admin.challenge.republish.failed";
        }
        privateChatUpdateHandler.showManageChallenges(user.getTgId(), messageId, user, botMessages.text(user.getLocale(), key, challengeId));
    }

    private void showChallengeResult(CallbackQuery callback, TgUser user, String text) {
        bot.execute(new AnswerCallbackQuery(callback.id()).text(text));
        privateChatUpdateHandler.showManageChallenges(user.getTgId(), callback.maybeInaccessibleMessage().messageId(), user, text);
    }

    private String parseLocaleCode(String callbackData) {
        if (callbackData == null || !callbackData.startsWith(UserKeyboardFactory.SET_LOCALE_CALLBACK_PREFIX)) {
            return null;
        }
        String localeCode = callbackData.substring(UserKeyboardFactory.SET_LOCALE_CALLBACK_PREFIX.length()).trim().toLowerCase(Locale.ROOT);
        return ("ru".equals(localeCode) || "en".equals(localeCode)) ? localeCode : null;
    }

    private Integer parseId(String callbackData, String prefix) {
        if (callbackData == null || !callbackData.startsWith(prefix)) {
            return null;
        }
        try {
            return Integer.parseInt(callbackData.substring(prefix.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long extractPrivateChatId(CallbackQuery callbackQuery) {
        MaybeInaccessibleMessage message = callbackQuery.maybeInaccessibleMessage();
        if (message == null || message.chat() == null) {
            return null;
        }
        return message.chat().type() == Chat.Type.Private ? message.chat().id() : null;
    }
}
