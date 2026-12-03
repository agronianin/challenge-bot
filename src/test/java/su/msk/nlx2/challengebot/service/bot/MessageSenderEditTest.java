package su.msk.nlx2.challengebot.service.bot;

import com.pengrad.telegrambot.TelegramBot;
import com.pengrad.telegrambot.model.request.InlineKeyboardButton;
import com.pengrad.telegrambot.model.request.InlineKeyboardMarkup;
import com.pengrad.telegrambot.request.EditMessageReplyMarkup;
import com.pengrad.telegrambot.request.EditMessageText;
import com.pengrad.telegrambot.response.BaseResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Проверяет запросы изменения существующего сообщения и обработку отказов Telegram.
class MessageSenderEditTest {
    // Уже показанный текст с нужными кнопками считается успехом. Обычный отказ разрешает отправить новый экран.
    @Test
    void acceptsIdenticalEditAndReportsOrdinaryRejection() {
        TelegramBot bot = mock(TelegramBot.class);
        BaseResponse unchanged = mock(BaseResponse.class);
        when(unchanged.errorCode()).thenReturn(400);
        when(unchanged.description()).thenReturn("Bad Request: message is not modified: specified new message content is the same");
        BaseResponse rejected = mock(BaseResponse.class);
        when(rejected.errorCode()).thenReturn(400);
        when(rejected.description()).thenReturn("Bad Request: message can't be edited");
        when(bot.execute(any(EditMessageText.class))).thenReturn(unchanged, rejected);
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup(new InlineKeyboardButton("Назад").callbackData("back"));
        MessageSender sender = new MessageSender(bot);

        assertThat(sender.editText(10L, 20, "<b>Меню</b>", keyboard)).isTrue();
        assertThat(sender.editText(10L, 20, "<b>Каталог</b>", null)).isFalse();

        ArgumentCaptor<EditMessageText> edit = ArgumentCaptor.forClass(EditMessageText.class);
        verify(bot, times(2)).execute(edit.capture());
        assertThat(edit.getAllValues().getFirst().getParameters()).containsEntry("chat_id", 10L).containsEntry("message_id", 20)
                .containsEntry("text", "<b>Меню</b>").containsEntry("parse_mode", "HTML").containsEntry("reply_markup", keyboard);
        assertThat(edit.getAllValues().getLast().getParameters()).doesNotContainKey("reply_markup");
    }

    // Telegram подтверждает снятие кнопок с указанного сообщения. Запрос отправляется с пустой клавиатурой.
    @Test
    void clearsOnlyTheInlineKeyboard() {
        TelegramBot bot = mock(TelegramBot.class);
        BaseResponse success = mock(BaseResponse.class);
        when(success.isOk()).thenReturn(true);
        when(bot.execute(any(EditMessageReplyMarkup.class))).thenReturn(success);

        assertThat(new MessageSender(bot).clearInlineKeyboard(10L, 20)).isTrue();

        ArgumentCaptor<EditMessageReplyMarkup> edit = ArgumentCaptor.forClass(EditMessageReplyMarkup.class);
        verify(bot).execute(edit.capture());
        assertThat(edit.getValue().getParameters()).containsEntry("chat_id", 10L)
                .containsEntry("message_id", 20).containsEntry("reply_markup", new InlineKeyboardMarkup());
    }
}
