# Open Targets 26.12 파일 확인

2026-12-31에 파일 5개를 받아 DuckDB로 열어 봤다. 임상 비교는 2026-12-29 기준으로 받은 ClinicalTrials.gov 폐암 임상 8,741건으로 했다.

## 쓸 열

| 파일 | 행 수 | 쓸 열 |
| --- | --- | --- |
| `disease` | 46,288 | `id`, `name`, `exactSynonyms`, `descendants` |
| `target` | 78,733 | `id`(Ensembl), `approvedSymbol`, `approvedName` |
| `drug_molecule` | 19,411 | `id`(ChEMBL), `name`, `parentId`, `drugType`, `maximumClinicalStage`, `synonyms[{label, source}]`, `tradeNames[{label, source}]` |
| `drug_mechanism_of_action` | 8,526 | `chemblIds[]`, `targets[]`, `actionType`, `mechanismOfAction`, `curation` |
| `clinical_report` | 237,073 | `id`, `source`, `drugs[{drugFromSource, drugId}]`, `diseases[{diseaseFromSource, diseaseId}]`, `url` |

`association_overall_direct`는 폴더가 있는 것만 확인했다. 열은 아직 보지 않았다.

## 주의할 점

- `clinical_report.id`는 임상 번호가 **소문자**다(`nct03784599`). 그대로 비교하면 한 건도 이어지지 않고 오류도 나지 않는다.
- `clinical_report`에는 다른 출처도 섞여 있다. `source = 'ClinicalTrials.gov'`인 172,433건만 쓴다.
- `drug_molecule.synonyms` 중 `source = 'AACT'`인 이름은 믿을 수 없다. 오시머티닙의 다른 이름에 `gefitinib`, `erlotinib`, `afatinib` 같은 **다른 약**이 들어 있다. 이름 찾기에는 `ChEMBL` 출처와 `tradeNames`만 쓴다.
- 임상 상태는 두 출처가 132건 다르다. Open Targets가 더 오래된 값이라 ClinicalTrials.gov 값을 쓴다.
- 염 형태가 따로 등록된 약이 있다(`OSIMERTINIB MESYLATE`의 `parentId`는 `OSIMERTINIB`). 폐암 임상에 이런 약이 53개 나온다. 상위 약으로 모을지 정해야 한다.

## 이어지는 비율

| 무엇 | 결과 |
| --- | --- |
| 약이 있는 임상 중 표준 약 번호와 이어지는 것 | 6,661건 중 4,860건 (73%) |
| 그중 중단된 임상 | 948건 중 712건 (75%) |
| 이어진 약 중 표적 정보가 있는 것 | 1,098개 중 885개 (81%) |

이어지지 않은 1,801건은 796건이 파일에 임상 자체가 없고, 1,005건은 임상은 있지만 약에 표준 번호가 없다.

## 질문 3번을 따라가 본 결과

EGFR에 작용하는 약 65개 → 그 약을 시험한 폐암 임상 976건 → 그중 중단된 임상 106건.
