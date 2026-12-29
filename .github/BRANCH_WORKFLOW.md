# 브랜치와 병합 규칙

| 브랜치 | 역할 | 어디서 만드나 | 어디로 합치나 | 병합 방식 |
| --- | --- | --- | --- | --- |
| `main` | 배포 가능한 상태 | - | - | - |
| `dev` | 다음 배포에 들어갈 작업을 모으는 곳 | `main` | `main` | merge commit |
| `<type>/<이슈번호>/<키워드>` | 작업 하나 | `dev` | `dev` | squash |
| `hotfix/<이슈번호>/<키워드>` | 운영 장애 긴급 수정 | `main` | `main` | merge commit |

type: `feat`, `fix`, `refactor`, `perf`, `test`, `docs`, `chore`

## 평소 작업

1. 이슈를 만든다. 완료 조건을 한 줄이라도 적는다.
2. 최신 `dev`에서 브랜치를 만든다. 예: `feat/12/trial-collector`
3. `dev`로 PR을 연다. CI가 통과하고 변경 내용을 직접 읽은 뒤 squash로 병합한다.
4. 병합한 브랜치는 지운다.

`main`과 `dev`에는 직접 push하지 않는다. 저장소를 처음 만들 때 올린 첫 커밋만 예외다.

## 배포

`dev` → `main` PR을 열고 merge commit으로 병합한다. squash하면 두 브랜치의 이력이 갈라져 다음 배포 때 충돌이 난다.
배포 뒤에 `main`을 `dev`로 되돌려 합치지 않는다. 내용이 이미 같다.

## 긴급 수정

`dev`에 아직 배포하면 안 되는 작업이 있을 때만 쓴다.

1. `main`에서 `hotfix/*`를 만들고 `main`으로 PR을 연다.
2. 병합한 뒤 `dev`에서 `chore/<이슈번호>/<키워드>`를 만들고 `main`을 합쳐 `dev`로 PR을 연다.
   이 PR은 merge commit으로 병합한다.
