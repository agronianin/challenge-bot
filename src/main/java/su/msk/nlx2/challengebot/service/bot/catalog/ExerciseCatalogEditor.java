package su.msk.nlx2.challengebot.service.bot.catalog;

import com.pengrad.telegrambot.model.Message;
import com.pengrad.telegrambot.model.Video;
import com.pengrad.telegrambot.model.request.ForceReply;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import su.msk.nlx2.challengebot.model.DayExercise;
import su.msk.nlx2.challengebot.model.Exercise;
import su.msk.nlx2.challengebot.model.ExerciseType;
import su.msk.nlx2.challengebot.model.TgUser;
import su.msk.nlx2.challengebot.model.message.CatalogPosition;
import su.msk.nlx2.challengebot.model.message.ConversationSession;
import su.msk.nlx2.challengebot.model.message.ExerciseEditState;
import su.msk.nlx2.challengebot.model.message.ReviewEdit;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.model.type.ExerciseEditField;
import su.msk.nlx2.challengebot.model.type.ExerciseGroupOption;
import su.msk.nlx2.challengebot.model.type.ProgramActionResult;
import su.msk.nlx2.challengebot.model.type.RepsUnit;
import su.msk.nlx2.challengebot.repository.ExerciseRepository;
import su.msk.nlx2.challengebot.repository.ExerciseTypeRepository;
import su.msk.nlx2.challengebot.service.BotMessages;
import su.msk.nlx2.challengebot.service.ChallengeReviewService;
import su.msk.nlx2.challengebot.service.DailyRunner;
import su.msk.nlx2.challengebot.service.ExerciseAlternativeService;
import su.msk.nlx2.challengebot.service.bot.ExerciseDescription;
import su.msk.nlx2.challengebot.service.bot.MessageSender;
import su.msk.nlx2.challengebot.service.bot.conversation.ConversationService;
import su.msk.nlx2.challengebot.service.bot.keyboard.ExerciseEditorKeyboard;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;

@Component
@RequiredArgsConstructor
public class ExerciseCatalogEditor {
    private final ExerciseRepository exercises;
    private final ExerciseTypeRepository types;
    private final TransactionTemplate transactions;
    private final ConversationService conversations;
    private final MessageSender sender;
    private final BotMessages messages;
    private final ExerciseEditorKeyboard keyboards;
    private final ExerciseCatalogBrowser browser;
    private final ExerciseAlternativeService alternatives;
    private final CatalogScreen screen;
    private final ChallengeReviewService reviews;
    private final DailyRunner dailyRunner;

    public void openForReview(TgUser user, DayExercise assignment, int messageId) {
        if (!user.isAdmin() || user.getId() == null) {
            return;
        }
        long chatId = user.getTgId();
        close(chatId);
        screen.rememberSearch(chatId);
        ReviewEdit edit = new ReviewEdit(assignment.getId(), assignment.getReviewRevision(), user.getId(), messageId);
        showEditor(chatId, user.getLocale(), assignment.getExercise().getId(), null, null, null, edit);
    }

    public boolean acceptsAction(long chatId, String data) {
        ConversationSession session = currentSession(chatId);
        return session != null && session.getExerciseEdit() != null && data.startsWith("xed:" + session.getExerciseEdit().token() + ":");
    }

    public void handle(long chatId, TgUser user, String callbackData) {
        if (!user.isAdmin() || !Objects.equals(user.getTgId(), chatId)) {
            return;
        }
        String[] parts = callbackData.split(":", -1);
        if ((parts.length != 3 && parts.length != 5) || !parts[0].equals("xed")) {
            return;
        }
        Locale locale = user.getLocale();
        boolean deleting = parts[1].equals("delete");
        if (parts[1].equals("open") || deleting) {
            int id = parseInteger(parts[2], 0);
            String type = parts.length == 5 ? parts[3] : "all";
            int page = parts.length == 5 ? parseInteger(parts[4], -1) : 0;
            if (id > 0 && page >= 0 && (type.equals("all") || type.matches("[0-9a-f]{32}"))) {
                close(chatId);
                CatalogPosition position = new CatalogPosition(type, page);
                showEditor(chatId, locale, id, position, deleting ? ExerciseEditField.DELETE : null, null, null);
                screen.suspendCard(chatId, keyboards.backToList(locale, position));
            }
            return;
        }
        if (parts.length != 3) {
            return;
        }
        ConversationSession session = currentSession(chatId);
        ExerciseEditState state = session == null ? null : session.getExerciseEdit();
        if (state == null || !state.token().equals(parts[1])) {
            return;
        }
        String action = parts[2];
        ReviewEdit review = session.getReviewEdit();
        if (review != null) {
            DayExercise current = reviews.currentEdit(review).orElse(null);
            if (current == null || !Objects.equals(user.getId(), review.administratorId())) {
                closeUnavailableReview(chatId, locale);
                return;
            }
            if (state.field() == null && handleReviewAction(user, session, current, action)) {
                return;
            }
        }
        if (state.field() == null) {
            if (action.equals("card")) {
                close(chatId);
            } else {
                openField(chatId, locale, session, state, action);
            }
            return;
        }
        if (action.equals("cancel")) {
            if (state.field() == ExerciseEditField.DELETE) {
                close(chatId);
            } else if (state.field() == ExerciseEditField.NEW_TYPE) {
                deletePrompt(chatId, state);
                showTypes(chatId, locale, session, state.exercise(), state.catalogPosition(), state.typeNames(), state.typePage(), null);
            } else {
                showMenu(chatId, locale, state.exercise().getId(), state.catalogPosition(), null);
            }
        } else if (state.field() == ExerciseEditField.TYPES) {
            handleTypeAction(chatId, locale, session, state, action);
        } else if (state.field() == ExerciseEditField.GROUP) {
            handleGroupAction(chatId, locale, session, state, action);
        } else if (state.field() == ExerciseEditField.DELETE && action.equals("confirm")) {
            deleteExercise(chatId, user, state);
        } else {
            applyChoice(chatId, locale, session, state, action);
        }
    }

    private boolean handleReviewAction(TgUser user, ConversationSession session, DayExercise assignment, String action) {
        long chatId = user.getTgId();
        Locale locale = user.getLocale();
        ReviewEdit review = session.getReviewEdit();
        Exercise exercise = session.getExerciseEdit().exercise();
        if (action.equals("cancel")) {
            showMenu(chatId, locale, exercise.getId(), null, null);
            return true;
        }
        if (action.equals("replace") || action.startsWith("page-")) {
            int page = action.equals("replace") ? 0 : parseInteger(action.substring("page-".length()), 0);
            List<Exercise> options = reviews.replacementOptions(review.assignmentId(), review.revision(), user);
            // Каждой странице выдаём новый токен, чтобы запоздалый выбор с другой страницы не менял задание.
            ExerciseEditState state = new ExerciseEditState(token(), exercise, null, null, List.of(), 0, null);
            session.setExerciseEdit(state);
            String key = options.isEmpty() ? "challenge.review.no_replacements" : "challenge.review.choose_replacement";
            screen.showEditor(chatId, state, messages.text(locale, key), keyboards.replacementOptions(locale, state, options, page));
            return true;
        }
        if (!action.startsWith("choose-")) {
            return false;
        }
        int exerciseId = parseInteger(action.substring("choose-".length()), -1);
        if (exerciseId > 0 && dailyRunner.replaceReview(review.assignmentId(), review.revision(), exerciseId, user) == ProgramActionResult.SUCCESS) {
            close(chatId);
            dailyRunner.refreshExercisePreviews(assignment.getProgramDay().getId());
        } else {
            showMenu(chatId, locale, exercise.getId(), null, "changed");
        }
        return true;
    }

    public void handleInput(MessageHandlerContext context) {
        if (context.privateChatId() != context.tgUserId()) {
            return;
        }
        long chatId = context.privateChatId();
        ConversationSession session = currentSession(chatId);
        if (session == null) {
            return;
        }
        if (!context.admin()) {
            close(chatId);
            return;
        }
        ExerciseEditState state = session.getExerciseEdit();
        if (state == null || state.promptMessageId() == null) {
            return;
        }
        if (session.getReviewEdit() != null && reviews.currentEdit(session.getReviewEdit()).isEmpty()) {
            closeUnavailableReview(chatId, context.locale());
            return;
        }
        Message reply = context.message().replyToMessage();
        if (reply == null || !state.promptMessageId().equals(reply.messageId())) {
            renderField(chatId, context.locale(), state, "reply");
            return;
        }
        String text = context.text();
        if (state.field() == ExerciseEditField.COMMENT && text != null && text.length() <= 700) {
            Exercise exercise = state.exercise();
            int amount = Boolean.TRUE.equals(exercise.getStaticReps()) ? exercise.getStaticRepsValue() : exercise.getDynamicBaseReps();
            if (!ExerciseDescription.isValid(text, Math.max(1, amount))) {
                rejectValue(context, session, state, "invalid.comment_formula");
                return;
            }
        }
        Integer updated = save(session, () -> applyInput(context, state));
        if (updated == null) {
            rejectValue(context, session, state, "invalid." + state.field().key());
            return;
        }
        finish(chatId, context.locale(), state, updated);
        if (updated == 1) {
            sender.deleteMessage(chatId, context.message().messageId());
        }
    }

    private void rejectValue(MessageHandlerContext context, ConversationSession session, ExerciseEditState state, String error) {
        renderField(context.privateChatId(), context.locale(), state, error);
        // Удаляем только ответ на запрос редактора. Произвольные сообщения вне диалога остаются в чате.
        if (session.getReviewEdit() != null) {
            sender.deleteMessage(context.privateChatId(), context.message().messageId());
        }
    }

    public void close(long chatId) {
        screen.closeEditor(chatId);
    }

    private void closeUnavailableReview(long chatId, Locale locale) {
        close(chatId);
        sender.sendText(chatId, messages.text(locale, "challenge.review.unavailable"));
    }

    private void deletePrompt(long chatId, ExerciseEditState state) {
        if (state != null && state.promptMessageId() != null) {
            sender.deleteMessage(chatId, state.promptMessageId());
        }
    }

    private ConversationSession currentSession(long chatId) {
        return conversations.find(chatId).filter(session -> session.getStep() == ConversationStep.EXERCISE_EDIT).orElse(null);
    }

    private void showMenu(long chatId, Locale locale, int id, CatalogPosition position, String status) {
        ConversationSession session = currentSession(chatId);
        if (session != null) {
            showEditor(chatId, locale, id, position, null, status, session.getReviewEdit());
        }
    }

    private void showEditor(long chatId, Locale locale, int id, CatalogPosition position, ExerciseEditField field, String status, ReviewEdit review) {
        screen.clearEditorInput(chatId);
        Exercise exercise = review == null ? exercises.findById(id).orElse(null)
                : reviews.currentEdit(review).map(DayExercise::getExercise).filter(current -> current.getId().equals(id)).orElse(null);
        if (exercise == null) {
            if (review == null) {
                screen.showEditor(chatId, null, messages.text(locale, "editor.missing"), keyboards.backToList(locale, position));
            } else {
                closeUnavailableReview(chatId, locale);
            }
            return;
        }
        ExerciseEditState state = new ExerciseEditState(token(), exercise, position, field, List.of(), 0, null);
        ConversationSession session = conversations.start(chatId, ConversationStep.EXERCISE_EDIT);
        session.setExerciseEdit(state);
        session.setReviewEdit(review);
        if (field == ExerciseEditField.DELETE) {
            renderField(chatId, locale, state, status);
            return;
        }
        if (review != null) {
            String note = messages.text(locale, "challenge.review.edit_scope");
            if (status != null) {
                note += "\n\n" + messages.text(locale, "editor." + status);
            }
            browser.showReviewCard(chatId, locale, state, note, keyboards.menu(locale, state, true));
            if (!screen.hasEditor(chatId) && reviews.currentEdit(review).isPresent()) {
                sender.sendText(chatId, messages.text(locale, "editor.card_failed"));
            }
            return;
        }
        String name = displayValue(locale, exercise.getName(), 200);
        String title = messages.text(locale, "editor.menu", name, Integer.toString(id));
        screen.showEditor(chatId, state, withStatus(locale, title, status), keyboards.menu(locale, state, false));
    }

    private void openField(long chatId, Locale locale, ConversationSession session, ExerciseEditState state, String action) {
        for (ExerciseEditField field : ExerciseEditField.values()) {
            if (field.key().equals(action) && field.isAvailable(state.exercise())) {
                if (field == ExerciseEditField.TYPES) {
                    showTypes(chatId, locale, session, state.exercise(), state.catalogPosition(), types.findNames(), 0, null);
                } else {
                    showField(chatId, locale, session, state, field);
                }
                return;
            }
        }
    }

    private void showField(long chatId, Locale locale, ConversationSession session, ExerciseEditState previous, ExerciseEditField field) {
        String token = token();
        Exercise exercise = previous.exercise();
        CatalogPosition position = previous.catalogPosition();
        deletePrompt(chatId, previous);
        ExerciseEditState state = new ExerciseEditState(token, exercise, position, field, previous.typeNames(), previous.typePage(), null);
        session.setExerciseEdit(state);
        renderField(chatId, locale, state, null);
        if (currentSession(chatId) != session || switch (field) {
            case MODE, UNIT, ENABLED, DIFFICULTY, GROUP -> true;
            default -> false;
        }) {
            return;
        }
        String prompt = messages.text(locale, "editor.prompt." + field.key());
        Integer messageId = sender.sendTextWithResult(chatId, prompt, new ForceReply()).messageId();
        session.setExerciseEdit(new ExerciseEditState(token, exercise, position, field, state.typeNames(), state.typePage(), messageId));
        if (currentSession(chatId) != session) {
            if (messageId != null) {
                sender.deleteMessage(chatId, messageId);
            }
            return;
        }
        if (messageId == null) {
            renderField(chatId, locale, state, "prompt_failed");
        }
    }

    private void renderField(long chatId, Locale locale, ExerciseEditState state, String status) {
        Exercise exercise = state.exercise();
        ExerciseEditField field = state.field();
        String title = switch (field) {
            case DELETE -> messages.text(locale, "editor.delete.prompt", displayValue(locale, exercise.getName(), 200));
            case NEW_TYPE -> keyboards.fieldLabel(locale, field);
            default -> keyboards.fieldLabel(locale, field) + "\n" + messages.text(locale, "editor.current", currentValue(locale, exercise, field));
        };
        screen.showEditor(chatId, state, withStatus(locale, title, status), keyboards.field(locale, state));
    }

    private String currentValue(Locale locale, Exercise exercise, ExerciseEditField field) {
        return switch (field) {
            case MODE -> messages.text(locale, Boolean.TRUE.equals(exercise.getStaticReps()) ? "editor.fixed" : "editor.calculated");
            case ENABLED -> messages.text(locale, Boolean.TRUE.equals(exercise.getEnabled()) ? "editor.on" : "editor.off");
            case UNIT -> messages.text(locale, exercise.getRepsUnit() == RepsUnit.SEC ? "editor.seconds" : "editor.reps");
            case VIDEO -> currentVideo(locale, exercise);
            case VARIANT_REPS_PERCENT -> exercise.getVariantRepsPercent() + "%";
            default -> displayValue(locale, field.readFrom(exercise), 900);
        };
    }

    private void handleGroupAction(long chatId, Locale locale, ConversationSession session, ExerciseEditState state, String action) {
        Exercise exercise = state.exercise();
        if (action.equals("group-back")) {
            showField(chatId, locale, session, state, ExerciseEditField.GROUP);
            return;
        }
        for (ExerciseGroupOption option : ExerciseGroupOption.values()) {
            String key = option.key();
            if (action.equals("info-" + key)) {
                ExerciseEditState detail = new ExerciseEditState(token(), exercise, state.catalogPosition(), state.field(), List.of(), 0, null);
                session.setExerciseEdit(detail);
                String title = messages.text(locale, "editor.group." + key + ".name");
                String description = messages.text(locale, "editor.group." + key + ".description");
                screen.showEditor(chatId, detail, title + "\n\n" + description, keyboards.groupOption(locale, detail, option));
                return;
            }
            if (action.equals("set-" + key) && option.canAssignTo(exercise)) {
                ExerciseEditField field = ExerciseEditField.GROUP;
                int updated = save(session, () -> exercises.editField(exercise.getId(), field, exercise.getSelectionGroup(), option.getValue()));
                finish(chatId, locale, state, updated);
                return;
            }
        }
    }

    private String currentVideo(Locale locale, Exercise exercise) {
        String path = displayValue(locale, exercise.getVideoPath(), 900);
        if (exercise.getFileId() == null || exercise.getFileId().isBlank()) {
            return path;
        }
        String telegram = messages.text(locale, "editor.telegram_video");
        return exercise.getVideoPath() == null || exercise.getVideoPath().isBlank() ? telegram : telegram + "\n" + path;
    }

    private String displayValue(Locale locale, Object value, int limit) {
        if (value == null || value.toString().isBlank()) {
            return messages.text(locale, "editor.empty");
        }
        String text = value.toString();
        int characters = text.codePointCount(0, text.length());
        String shortened = characters > limit ? text.substring(0, text.offsetByCodePoints(0, limit)) + "…" : text;
        return ExerciseCatalogBrowser.escape(shortened);
    }

    private void showTypes(
            long chatId,
            Locale locale,
            ConversationSession session,
            Exercise exercise,
            CatalogPosition position,
            List<String> names,
            int page,
            String status
    ) {
        ExerciseEditState state = new ExerciseEditState(token(), exercise, position, ExerciseEditField.TYPES, names, page, null);
        session.setExerciseEdit(state);
        String title = withStatus(locale, messages.text(locale, "editor.type.choose"), status);
        screen.showEditor(chatId, state, title, keyboards.types(locale, state));
    }

    private void handleTypeAction(long chatId, Locale locale, ConversationSession session, ExerciseEditState state, String action) {
        int page = state.typePage();
        if (action.equals("done")) {
            close(chatId);
        } else if (action.equals("next") && (page + 1) * ExerciseEditorKeyboard.TYPE_PAGE_SIZE < state.typeNames().size()) {
            showTypes(chatId, locale, session, state.exercise(), state.catalogPosition(), state.typeNames(), page + 1, null);
        } else if (action.equals("previous") && page > 0) {
            showTypes(chatId, locale, session, state.exercise(), state.catalogPosition(), state.typeNames(), page - 1, null);
        } else if (action.equals("new_type")) {
            showField(chatId, locale, session, state, ExerciseEditField.NEW_TYPE);
        } else if (action.startsWith("type-")) {
            int index = parseInteger(action.substring("type-".length()), -1);
            int start = page * ExerciseEditorKeyboard.TYPE_PAGE_SIZE;
            if (index >= start && index - start < ExerciseEditorKeyboard.TYPE_PAGE_SIZE && index < state.typeNames().size()) {
                changeType(chatId, locale, session, state, state.typeNames().get(index));
            }
        }
    }

    private void changeType(long chatId, Locale locale, ConversationSession session, ExerciseEditState state, String name) {
        int id = state.exercise().getId();
        boolean removing = state.exercise().getTypes().stream().anyMatch(type -> type.getName().equals(name));
        int count = save(session, () -> removing ? exercises.removeType(id, name) : exercises.addType(id, name));
        if (session.getReviewEdit() != null && (count == 1 || reviews.currentEdit(session.getReviewEdit()).isEmpty())) {
            finish(chatId, locale, state, count);
            return;
        }
        Exercise current = exercises.findById(id).orElse(null);
        if (current == null) {
            showMenu(chatId, locale, id, state.catalogPosition(), null);
            return;
        }
        if (count == 1) {
            browser.refreshCard(chatId, locale, id, state.catalogPosition(), false);
        }
        boolean lastType = removing && current.getTypes().size() == 1
                && current.getTypes().stream().anyMatch(type -> type.getName().equals(name));
        String status = count == 1 ? "saved" : lastType ? "last_type" : "changed";
        List<String> names = types.findNames();
        int lastPage = Math.max(0, (names.size() - 1) / ExerciseEditorKeyboard.TYPE_PAGE_SIZE);
        showTypes(chatId, locale, session, current, state.catalogPosition(), names, Math.min(state.typePage(), lastPage), status);
    }

    private void applyChoice(long chatId, Locale locale, ConversationSession session, ExerciseEditState state, String action) {
        ExerciseEditField field = state.field();
        Exercise exercise = state.exercise();
        if (action.equals("clear") && field.canClear()) {
            finish(chatId, locale, state, save(session, () -> clearField(exercise, field)));
        } else if (field == ExerciseEditField.MODE && (action.equals("true") || action.equals("false"))) {
            boolean fixed = Boolean.parseBoolean(action);
            int amount = Boolean.TRUE.equals(exercise.getStaticReps()) ? exercise.getStaticRepsValue() : exercise.getDynamicBaseReps();
            finish(chatId, locale, state, save(session, () -> exercises.editLoad(exercise, fixed, amount)));
        } else {
            Object value = switch (field) {
                case ENABLED -> action.equals("true") || action.equals("false") ? Boolean.valueOf(action) : null;
                case UNIT -> action.equals("REPS") || action.equals("SEC") ? RepsUnit.valueOf(action) : null;
                case DIFFICULTY -> action.matches("[1-5]") ? Integer.valueOf(action) : null;
                default -> null;
            };
            if (value != null) {
                int updated = save(session, () -> exercises.editField(exercise.getId(), field, field.readFrom(exercise), value));
                finish(chatId, locale, state, updated);
            }
        }
    }

    private Integer save(ConversationSession session, Supplier<Integer> change) {
        return dailyRunner.editExercise(session.getExerciseEdit().exercise().getId(), session.getReviewEdit(), change);
    }

    private int clearField(Exercise exercise, ExerciseEditField field) {
        return field == ExerciseEditField.VIDEO ? exercises.editVideo(exercise, null, null)
                : exercises.editField(exercise.getId(), field, field.readFrom(exercise), null);
    }

    private Integer applyInput(MessageHandlerContext context, ExerciseEditState state) {
        Exercise exercise = state.exercise();
        ExerciseEditField field = state.field();
        Video video = context.video();
        if (field == ExerciseEditField.VIDEO && video != null && video.fileId() != null && !video.fileId().isBlank()) {
            return exercises.editVideo(exercise, null, video.fileId());
        }
        Object value = validate(field, context.text());
        if (value == null) {
            return null;
        }
        int id = exercise.getId();
        return switch (field) {
            case BASE, FIXED -> exercises.editLoad(exercise, field == ExerciseEditField.FIXED, (Integer) value);
            case NEW_TYPE -> addNewType(id, (String) value);
            case VIDEO -> exercises.editVideo(exercise, (String) value, null);
            case ALTERNATIVE -> editAlternative(exercise, (Integer) value);
            default -> exercises.editField(id, field, field.readFrom(exercise), value);
        };
    }

    private Object validate(ExerciseEditField field, String text) {
        if (text == null || text.isBlank() || text.startsWith("/")) {
            return null;
        }
        return switch (field) {
            case BASE, FIXED -> {
                int value = parseInteger(text, -1);
                yield value < 0 ? null : value;
            }
            case NAME -> shortText(text, 200);
            case ALTERNATIVE, VARIANT_REPS_PERCENT -> {
                int value = parseInteger(text.trim(), -1);
                yield value > 0 ? value : null;
            }
            case NEW_TYPE -> text.indexOf(';') < 0 && text.indexOf('|') < 0 ? shortText(text, 100) : null;
            // Оставляем место в подписи Telegram для названия и персональной нагрузки.
            case COMMENT -> text.length() <= 700 ? text : null;
            case VIDEO -> MessageSender.existingVideo(text).isPresent() ? text : null;
            default -> null;
        };
    }

    private String shortText(String text, int limit) {
        return text.length() <= limit && text.codePoints().noneMatch(Character::isISOControl) ? text : null;
    }

    private int addNewType(int id, String name) {
        if (exercises.findById(id).isEmpty()) {
            return 0;
        }
        ExerciseType type = new ExerciseType();
        type.setName(name);
        types.insertIfAbsent(type);
        return exercises.addType(id, name);
    }

    private Integer editAlternative(Exercise exercise, Integer candidateId) {
        Exercise source = exercises.findById(exercise.getId()).orElse(null);
        if (source == null) {
            return 0;
        }
        Exercise candidate = exercises.findById(candidateId).orElse(null);
        if (candidate == null || !alternatives.isValidAlternative(source, candidate)) {
            return null;
        }
        return exercises.editField(exercise.getId(), ExerciseEditField.ALTERNATIVE, exercise.getAlternativeExerciseId(), candidateId);
    }

    private void deleteExercise(long chatId, TgUser user, ExerciseEditState state) {
        int id = state.exercise().getId();
        CatalogPosition position = state.catalogPosition();
        Integer removed = transactions.execute(status -> {
            if (exercises.hasReferences(id)) {
                return 0;
            }
            exercises.deleteTypeLinks(id);
            return exercises.deleteById(id);
        });
        if (Objects.equals(removed, 1)) {
            close(chatId);
            browser.showList(chatId, user, position.type(), position.page());
        } else {
            showMenu(chatId, user.getLocale(), id, position, "delete.in_use");
        }
    }

    private void finish(long chatId, Locale locale, ExerciseEditState state, int updated) {
        int id = state.exercise().getId();
        CatalogPosition position = state.catalogPosition();
        ExerciseEditField field = state.field();
        ConversationSession session = currentSession(chatId);
        ReviewEdit review = session == null ? null : session.getReviewEdit();
        if (updated == 1) {
            close(chatId);
            if (position != null) {
                browser.refreshCard(chatId, locale, id, position, field == ExerciseEditField.VIDEO);
            }
            return;
        }
        if (review != null && reviews.currentEdit(review).isEmpty()) {
            closeUnavailableReview(chatId, locale);
            return;
        }
        Exercise current = exercises.findById(id).orElse(null);
        String status = field == ExerciseEditField.NAME ? "name_conflict" : "changed";
        if (current == null || (field != ExerciseEditField.NEW_TYPE && !field.isAvailable(current))) {
            showMenu(chatId, locale, id, position, status);
            return;
        }
        if (session != null) {
            ExerciseEditState refreshed = new ExerciseEditState(
                    token(),
                    current,
                    position,
                    field,
                    state.typeNames(),
                    state.typePage(),
                    state.promptMessageId()
            );
            session.setExerciseEdit(refreshed);
            renderField(chatId, locale, refreshed, status);
        }
    }

    private String withStatus(Locale locale, String title, String key) {
        return key == null ? title : title + "\n\n" + ExerciseCatalogBrowser.escape(messages.text(locale, "editor." + key));
    }

    private int parseInteger(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private String token() {
        return UUID.randomUUID().toString();
    }
}
