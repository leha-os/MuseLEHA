package com.leha.museleha;

/** Swipe-to-reply pure logic (Ha 27/12/2026). */
public final class SwipeReplyTest {
    private static int checks;
    private static void ok(boolean cond, String name) {
        checks++;
        if (!cond) throw new AssertionError("FAIL: " + name);
    }
    public static void main(String[] args) {
        // Horizontal lock: clear right swipe locks, vertical does not.
        ok(SwipeReply.locksHorizontally(40, 5), "right swipe locks");
        ok(!SwipeReply.locksHorizontally(10, 2), "tiny move no lock");
        ok(!SwipeReply.locksHorizontally(40, 40), "diagonal no lock");
        ok(!SwipeReply.locksHorizontally(-60, 0), "left swipe no lock");
        ok(!SwipeReply.locksHorizontally(5, 80), "vertical scroll no lock");
        // Trigger threshold.
        ok(SwipeReply.triggers(56, 10), "56px triggers");
        ok(SwipeReply.triggers(90, 20), "long swipe triggers");
        ok(!SwipeReply.triggers(55, 0), "55px does not trigger");
        ok(!SwipeReply.triggers(80, 60), "mostly vertical no trigger");
        // Quote format + truncation.
        ok(SwipeReply.quoteText("hello").equals("> hello\n\n"),
                "single line quote");
        ok(SwipeReply.quoteText("a\nb").equals("> a\n> b\n\n"),
                "multi line quote");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append('x');
        String q = SwipeReply.quoteText(sb.toString());
        ok(q.startsWith("> ") && q.contains("…\n\n")
                && q.length() < 220, "long quote truncated to 200+ellipsis");
        ok(SwipeReply.quoteText(null).equals("> \n\n"), "null safe");
        // Script carries the same constants + reply icon + composer.
        String js = SwipeReply.script();
        ok(js.contains("LOCK=14") && js.contains("TRIG=56")
                && js.contains("MAXT=76") && js.contains("QMAX=200"),
                "script constants match Java");
        ok(js.contains("translateX(") && js.contains("doReply")
                && js.contains("findComposer")
                && js.contains("touchmove"),
                "script has slide + icon + quote");
        ok(!js.contains("var tx="), "old crude handler gone");
        System.out.println("SwipeReplyTest: " + checks + " checks OK");
    }
}
