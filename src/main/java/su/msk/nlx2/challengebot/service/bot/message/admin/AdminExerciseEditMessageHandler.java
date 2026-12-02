package su.msk.nlx2.challengebot.service.bot.message.admin;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import su.msk.nlx2.challengebot.model.type.ConversationStep;
import su.msk.nlx2.challengebot.service.bot.catalog.ExerciseCatalogEditor;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandler;
import su.msk.nlx2.challengebot.service.bot.message.MessageHandlerContext;

@Component
@RequiredArgsConstructor
public class AdminExerciseEditMessageHandler extends MessageHandler {
    private final ExerciseCatalogEditor editor;

    @Override
    public ConversationStep getStep() {
        return ConversationStep.EXERCISE_EDIT;
    }

    @Override
    public void handle(MessageHandlerContext context) {
        editor.handleInput(context);
    }
}
