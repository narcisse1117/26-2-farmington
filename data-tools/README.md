# data-tools

공공데이터 확인과 관제 지도 레이어 만들기. 키는 레포 루트 `.env`를 읽는다 (값을 화면에 찍지 않음).

원본 파일은 GitHub에 올리지 않는다. 팀 구글 드라이브의 `다운로드 파일` 폴더를 받아서
`C:\Dev\Farming\다운로드 파일` (레포 옆)에 두거나, 다른 곳이면 `RAW_DIR` 환경변수로 경로를 알려 준다.

```
conda activate farming
pip install requests python-dotenv pandas openpyxl
cd C:\Dev\Farming\meonjeobom\data-tools
python check_new_apis.py      # 공공 API 키가 다 되는지
python build_layers.py        # 지도 레이어 다시 만들기 → backend/src/main/resources/static/data/
python build_care.py          # 에이전트용 돌봄·치료 자원 (build_layers 다음에 돌릴 것: ltc.json에 평가 등급을 붙임)
```

| 파일 | 하는 일 |
| --- | --- |
| build_care.py | 통합돌봄 자원(구별 8,131곳), 재택의료센터 67곳, 정신건강기관 144곳, 구별 치매 현황, 장기요양 평가 등급 |
| build_layers.py | 원본 + 공공 API → 서울 레이어 JSON 8개. 주소→좌표는 카카오, `.cache/`에 모아 둠 |
| check_new_apis.py | 심평원, DUR, 응급실, 중앙부처복지, 생명보험, 실종검색, 한파쉼터 |
| build_welfare.py | 한국사회보장정보원 중앙부처복지서비스 (노년 + 사고 대응 제도) → static/data/welfare.json. 상세 API 하루 한도가 작아 이미 받은 상세는 다시 안 부르고, 못 받으면 목록 요약만 둔다 |
| check_data.py | 응급실·기상·보행노인 API, 카카오, 다운로드 파일, 확인용 지도 (out/) |
| check_extra.py | 서울 생활인구, 화재 |
| check_seoul_welfare.py | 서울 복지서비스 상세 |
| check_safe182.py | 안전Dream 실종경보 (건수와 항목 이름만 출력) |
