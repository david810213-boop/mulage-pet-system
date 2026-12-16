"""把 CodeQL 的 SARIF 結果列成 GitHub Actions 註記，不用切到 Security 頁也看得到有沒有新問題。

用法：python3 .github/scripts/report-codeql.py <SARIF 所在資料夾>
"""
import glob
import json
import sys

MAX_ITEMS = 40


def main(folder: str) -> None:
    for path in sorted(glob.glob(f"{folder}/**/*.sarif", recursive=True)):
        with open(path, encoding="utf-8") as f:
            run = json.load(f)["runs"][0]
        rules = {r["id"]: r for ext in [run["tool"]["driver"], *run["tool"].get("extensions", [])] for r in ext.get("rules", [])}
        results = run.get("results", [])
        print(f"::notice title=CodeQL::{path.split('/')[-1]}：共 {len(results)} 項")
        for result in results[:MAX_ITEMS]:
            rule = rules.get(result["ruleId"], {})
            severity = rule.get("properties", {}).get("security-severity", "-")
            location = result["locations"][0]["physicalLocation"]
            uri = location["artifactLocation"]["uri"]
            line = location.get("region", {}).get("startLine", 1)
            text = result["message"]["text"].replace("%", "%25").replace("\r", " ").replace("\n", " ")
            print(f"::warning file={uri},line={line},title=CodeQL {result['ruleId']}（{severity}）::{text}")


if __name__ == "__main__":
    main(sys.argv[1])
