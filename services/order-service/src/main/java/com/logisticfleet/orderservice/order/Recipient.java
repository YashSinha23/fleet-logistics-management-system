package com.logisticfleet.orderservice.order;

// SELF resolves to the sender snapshot without storing a second copy of the name.
public record Recipient(String type, String fullName) {
    public static final Recipient SELF = new Recipient("SELF", null);

    public Recipient {
        if ("OTHER".equals(type)) {
            if (fullName == null || fullName.isBlank() || fullName.strip().length() > 150) {
                throw new IllegalArgumentException("Provide the recipient's full name.");
            }
            fullName = fullName.strip();
        } else if (!"SELF".equals(type) || fullName != null) {
            throw new IllegalArgumentException("Choose SELF without a name or OTHER with a name.");
        }
    }
}
