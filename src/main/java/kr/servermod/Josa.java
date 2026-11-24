package kr.servermod;

/**
 * 이름 뒤에 붙는 조사를 받침을 보고 고른다 — "을(를)" 같은 괄호 조사 대신(1.7.0 어색한 한국어 B, 11-24 사용자 "표대로 전부 고치기").
 *
 * <p>끝 글자가 한글이면 받침으로, 숫자면 읽는 소리로(영 · 일 · 삼 · 육 · 칠 · 팔 · 십은 받침 있음), 영어면 읽는 소리로(k · p · t · c · b · m · n · l · ng)
 * 받침 있음으로 본다(아래 영어 표 참고). 끝의 괄호 · 따옴표 · 공백 · 문장 부호는 건너뛴다. 서버 · 클라이언트 양쪽에서 쓴다.
 */
public final class Josa {

    private Josa() {
    }

    /** 끝 소리에 받침이 있나. 모르면 없음으로. */
    public static boolean hasFinal(String word) {
        return finalOf(word) != 0;
    }

    /** 을 / 를 */
    public static String eulReul(String word) {
        return hasFinal(word) ? "을" : "를";
    }

    /** 이 / 가 */
    public static String iGa(String word) {
        return hasFinal(word) ? "이" : "가";
    }

    /** 은 / 는 */
    public static String eunNeun(String word) {
        return hasFinal(word) ? "은" : "는";
    }

    /** 과 / 와 */
    public static String gwaWa(String word) {
        return hasFinal(word) ? "과" : "와";
    }

    /** 으로 / 로 — ㄹ 받침은 "로" */
    public static String euroRo(String word) {
        int last = finalOf(word);
        return last == 0 || last == 8 ? "로" : "으로";
    }

    /** 끝 소리의 받침 번호(한글 종성 0~27, 0 = 없음). ㄹ = 8. */
    private static int finalOf(String word) {
        if (word == null) {
            return 0;
        }
        for (int i = word.length() - 1; i >= 0; i--) {
            char c = word.charAt(i);
            if (c >= 0xAC00 && c <= 0xD7A3) {
                return (c - 0xAC00) % 28;
            }
            if (c >= '0' && c <= '9') {
                return switch (c) {
                    case '1', '7', '8' -> 8;      // 일 · 칠 · 팔 — ㄹ
                    case '3' -> 16;               // 삼 — ㅁ
                    case '0' -> i > 0 && Character.isDigit(word.charAt(i - 1)) ? 7 : 21; // 십 · 백(ㄱ쪽) / 영 — 받침 있음
                    case '6' -> 1;                // 육 — ㄱ
                    default -> 0;                 // 이 · 사 · 오 · 구
                };
            }
            if (Character.isLetter(c)) {
                // 영어는 읽는 소리로: Bot 봇 · Book 북 · Top 탑 · Mac 맥 · Sam 샘 · John 존 · King 킹 · Bill 빌 → 받침 있음,
                // Steve 스티브 · Max 맥스 · Ed 에드 · Dog 도그 → 없음
                char lower = Character.toLowerCase(c);
                char before = i > 0 ? Character.toLowerCase(word.charAt(i - 1)) : ' ';
                return switch (lower) {
                    case 'l' -> 8;
                    case 'm', 'n', 'k', 'p', 't', 'c', 'b' -> 1;
                    case 'g' -> before == 'n' ? 21 : 0;
                    default -> 0;
                };
            }
            // 괄호 · 따옴표 · 공백 · 부호는 건너뜀
        }
        return 0;
    }
}
