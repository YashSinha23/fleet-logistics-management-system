package com.logisticfleet.orderservice.order;

// Keep private access details attached to their stop without adding them to Order.Location.
public record BookingStop(Order.Location location, String unit, String instructions) {
    public BookingStop {
        unit = optionalText(unit, 100, false);
        instructions = optionalText(instructions, 500, true);
    }

    private static String optionalText(String value, int limit, boolean multiline) {
        if (value == null) return null;
        String text = value.strip();
        if (text.isEmpty()) return null;
        if (text.codePointCount(0, text.length()) > limit || text.codePoints().anyMatch(c ->
                Character.isISOControl(c) && !(multiline && (c == '\n' || c == '\r' || c == '\t')))) {
            throw new InvalidDetails();
        }
        return text;
    }

    static final class InvalidDetails extends RuntimeException {}
}
