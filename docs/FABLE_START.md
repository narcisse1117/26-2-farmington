# 시작 프롬프트 (그대로 붙여 넣기)

```
레포는 C:\Dev\Farming\meonjeobom 이야. 해커톤(12/18 17:00 시작) 전에 끝까지 구현하려고 해.

먼저 이 순서로 읽어:
1. CLAUDE.md (규칙·설계 원칙. 보안 규칙은 절대 어기지 마)
2. docs/PLAN.md (작업 순서와 완료 조건)
3. docs/screens.md 와 docs/design/*.png (화면 49개, P0부터)
4. docs/api.md 의 "사고 대응 (v2)" 절
5. backend/src/main/resources/playbooks/*.yml, demo/*.json, rules/support.yml

그다음 PLAN.md 0단계부터 8단계까지 차례로 진행해.
- 단계마다 완료 조건의 테스트를 먼저 쓰고, 통과시킨 뒤 다음 단계로.
- 단계가 끝날 때마다 git commit (한국어 메시지). push는 내가 할게.
- .env 값은 절대 출력하지 마. 채워졌는지만 확인.
- API 모양을 바꾸면 docs/api.md 도 같이 고쳐.
- 막히거나 내가 정해야 할 게 생기면 그 단계에서 멈추고 질문 한 줄로 물어봐.
- 안드로이드는 6단계에서. 화면은 docs/design 그림과 똑같이.

시작해.
```

## 넘겨받는 사람에게

- 형 PC의 레포 폴더가 연결된 상태로 시작해야 코드를 직접 고치고 `bash gradlew test`를 돌릴 수 있다.
- 실제 Gemini·한국AI통신 호출은 형 PC나 VM에서만 된다 (클라우드 작업 공간은 외부 연결이 막혀 있음). 키가 없어도 템플릿 문장으로 끝까지 돌아가게 만드는 게 3단계 완료 조건이다.
- 안드로이드 빌드·실행은 Android Studio에서 형이 직접 한다.
