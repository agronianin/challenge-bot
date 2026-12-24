package su.msk.nlx2.challengebot.model;

import java.util.Locale;

public record DaySaying(int sayingId, int revision, boolean approved, String textRu, String textEn) {
    public String text(Locale locale) {
        return "en".equals(locale.getLanguage()) ? textEn : textRu;
    }
}
