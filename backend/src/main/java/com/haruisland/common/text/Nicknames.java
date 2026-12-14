package com.haruisland.common.text;

import java.text.Normalizer;

/**
 * 닉네임을 저장·비교할 모양으로 바꾸는 한 곳. 가입(auth)과 닉네임 초대(island)가 같은 함수를 써야 한다.
 *
 * <p>두 기능이 각자 같은 코드를 두면 한쪽만 바뀌었을 때 "닉네임으로 찾기"가 오류 없이 조용히 실패한다 (가입은 NFC로 저장했는데 찾을 때 다른 모양).
 */
public final class Nicknames {

    private Nicknames() {}

    /**
     * 앞뒤 공백 제거, 유니코드 NFC 정규화.
     *
     * <p>같은 한글도 입력 환경에 따라 내부 표현이 다를 수 있어서(예: Mac에서 복사한 글자), 정규화하지 않으면 눈으로는 같은 닉네임이 둘 생긴다.
     * 대소문자는 바꾸지 않는다. 중복은 DB가 대소문자를 무시하고 막는다.
     */
    public static String normalize(String nickname) {
        return Normalizer.normalize(nickname.strip(), Normalizer.Form.NFC);
    }
}
