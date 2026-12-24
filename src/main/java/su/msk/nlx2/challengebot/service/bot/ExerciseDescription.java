package su.msk.nlx2.challengebot.service.bot;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ExerciseDescription {
    private static final String LOAD = "(?<![\\w#])#(?![\\w#])";
    private static final String FORMULA_CONTENT = "[^\\[\\]\\r\\n]*";
    private static final Pattern TEMPLATE = Pattern.compile(
            "\\[(" + FORMULA_CONTENT + LOAD + FORMULA_CONTENT + ")(\\]|(?=\\[|\\R|$))|" + LOAD,
            Pattern.UNICODE_CHARACTER_CLASS
    );

    private ExerciseDescription() {
    }

    public static String render(String description, int amount) {
        Matcher matcher = TEMPLATE.matcher(description);
        if (!matcher.find()) {
            return description;
        }
        StringBuilder result = new StringBuilder();
        do {
            String formula = matcher.group(1);
            if (formula != null && !"]".equals(matcher.group(2))) {
                throw new IllegalArgumentException("Unclosed load formula");
            }
            int value = formula == null ? amount : new Formula(formula, amount).evaluate();
            matcher.appendReplacement(result, Integer.toString(value));
        } while (matcher.find());
        return matcher.appendTail(result).toString();
    }

    public static boolean isValid(String description, int referenceAmount) {
        try {
            render(description, referenceAmount);
            return true;
        } catch (IllegalArgumentException | ArithmeticException e) {
            return false;
        }
    }

    private static final class Formula {
        private final String text;
        private final BigDecimal amount;
        private int offset;

        private Formula(String text, int amount) {
            this.text = text;
            this.amount = BigDecimal.valueOf(amount);
        }

        private int evaluate() {
            if (text.length() > 100) {
                throw new IllegalArgumentException("Load formula is too long");
            }
            BigDecimal result = sum();
            skipWhitespace();
            if (offset != text.length() || result.signum() < 0) {
                throw new IllegalArgumentException("Invalid load formula");
            }
            return result.setScale(0, RoundingMode.HALF_UP).intValueExact();
        }

        private BigDecimal sum() {
            BigDecimal value = product();
            while (true) {
                if (consume('+')) {
                    value = value.add(product());
                } else if (consume('-')) {
                    value = value.subtract(product());
                } else {
                    return value;
                }
            }
        }

        private BigDecimal product() {
            BigDecimal value = term();
            while (true) {
                if (consume('*')) {
                    value = value.multiply(term());
                } else if (consume('/')) {
                    value = value.divide(term(), MathContext.DECIMAL128);
                } else {
                    return value;
                }
            }
        }

        private BigDecimal term() {
            if (consume('#')) {
                return amount;
            }
            if (consume('(')) {
                BigDecimal value = sum();
                if (!consume(')')) {
                    throw new IllegalArgumentException("Unclosed parentheses in load formula");
                }
                return value;
            }
            int start = offset;
            while (offset < text.length() && text.charAt(offset) >= '0' && text.charAt(offset) <= '9') {
                offset++;
            }
            if (start == offset) {
                throw new IllegalArgumentException("Expected a number or load marker");
            }
            return new BigDecimal(text.substring(start, offset));
        }

        private boolean consume(char token) {
            skipWhitespace();
            if (offset >= text.length() || text.charAt(offset) != token) {
                return false;
            }
            offset++;
            return true;
        }

        private void skipWhitespace() {
            while (offset < text.length() && Character.isWhitespace(text.charAt(offset))) {
                offset++;
            }
        }
    }
}
