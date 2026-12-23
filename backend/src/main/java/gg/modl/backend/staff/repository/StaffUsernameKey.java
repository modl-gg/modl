package gg.modl.backend.staff.repository;

final class StaffUsernameKey {
    private static final int ASCII_CASE_OFFSET = 'a' - 'A';

    private StaffUsernameKey() {
    }

    static String of(String username) {
        char[] characters = username.toCharArray();
        for (int index = 0; index < characters.length; index++) {
            if (characters[index] >= 'A' && characters[index] <= 'Z') {
                characters[index] = (char) (characters[index] + ASCII_CASE_OFFSET);
            }
        }
        return new String(characters);
    }
}
