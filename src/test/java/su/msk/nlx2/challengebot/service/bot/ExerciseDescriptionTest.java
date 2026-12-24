package su.msk.nlx2.challengebot.service.bot;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// Проверяет подстановку нагрузки в формулы и сохранение остального текста описания.
class ExerciseDescriptionTest {
    // При личной нагрузке 15 бот округляет половину вверх, учитывает скобки и сохраняет хештег.
    @Test
    void rendersArithmeticAndStandaloneMarkers() {
        assertThat(ExerciseDescription.render("# и #, [2*#], [#/2], [2*(#+5)], [2*#+5]. [вариант] #техника", 15))
                .isEqualTo("15 и 15, 30, 8, 40, 35. [вариант] #техника");
    }

    // Редактор отклоняет незакрытые и ошибочные формулы для проверяемой нагрузки.
    @Test
    void detectsInvalidFormulas() {
        assertThat(ExerciseDescription.isValid("[2*# секунд", 15)).isFalse();
        assertThat(ExerciseDescription.isValid("[#/(15-#)]", 15)).isFalse();
        assertThat(ExerciseDescription.isValid("[#-16]", 15)).isFalse();
        assertThat(ExerciseDescription.isValid("[2*#] секунд", Integer.MAX_VALUE)).isFalse();
        assertThat(ExerciseDescription.isValid("[#техника]", 15)).isTrue();
    }
}
