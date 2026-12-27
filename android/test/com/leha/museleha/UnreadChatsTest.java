package com.leha.museleha;

import java.util.Arrays;
import java.util.Collections;

/** Unread-conversation badge: 1 chat = 1, 2 chats = 2,
 *  duplicates deduped, 0 hidden, >99 = 99+. */
public final class UnreadChatsTest {
    private static int checks;
    private static void eq(Object want, Object got, String what) {
        checks++;
        if (!java.util.Objects.equals(want, got)) {
            throw new AssertionError(what + ": want " + want + " got " + got);
        }
    }
    public static void main(String[] args) {
        eq(1, UnreadChats.countDistinct(
                Arrays.asList("/chat/abc")), "one conversation");
        eq(2, UnreadChats.countDistinct(
                Arrays.asList("/chat/abc", "/chat/def")), "two conversations");
        eq(2, UnreadChats.countDistinct(Arrays.asList(
                "/chat/abc", "/chat/abc", " /chat/def ", "/chat/def")),
                "duplicates deduped");
        eq(0, UnreadChats.countDistinct(
                Collections.<String>emptyList()), "zero");
        eq(0, UnreadChats.countDistinct(
                Arrays.asList("", "  ", null)), "blank keys ignored");
        eq(-1, UnreadChats.countDistinct(null), "unknown");
        eq("", UnreadChats.label(0), "zero hidden label");
        eq("", UnreadChats.label(-1), "unknown hidden label");
        eq("1", UnreadChats.label(1), "label 1");
        eq("2", UnreadChats.label(2), "label 2");
        eq("99", UnreadChats.label(99), "label 99");
        eq("99+", UnreadChats.label(100), "label 99+");
        eq("99+", UnreadChats.label(250), "label 250");
        eq(false, UnreadChats.visible(0), "zero invisible");
        eq(true, UnreadChats.visible(1), "one visible");
        // Script sanity: dedupe map + unknown sentinel present.
        eq(true, UnreadChats.SCRIPT.contains("seen[k]"), "script dedupes");
        eq(true, UnreadChats.SCRIPT.contains("count:-1"), "script unknown");
        System.out.println("UnreadChatsTest: " + checks + " checks OK");
    }
}
