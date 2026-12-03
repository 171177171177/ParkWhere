# 参与贡献

感谢你愿意改进这个项目。它很小，流程也很轻。

## 报告问题

请使用 [Issue 模板](.github/ISSUE_TEMPLATE/)，并尽量附上：

- 机型与 Android 版本
- 应用版本（设置页底部可见）
- 复现步骤，以及你期望看到的结果
- 截图；如果是崩溃，可在「设置 → 最近崩溃」里复制异常栈

## 提交代码

```bash
git clone https://github.com/171177171177/ParkWhere.git
cd REPO
git checkout -b fix/your-topic
```

改完请自测：

```bash
./build.sh                      # macOS / Linux
powershell -File .\build.ps1    # Windows

python3 tools/check_layouts.py  # 布局属性扫描
```

然后提交 PR，说明「解决了什么、怎么验证的」。

## 代码约定

- **不引入第三方依赖**。Java 侧只用 Android Framework API，这份克制是项目体积 164 KB 的原因。
- **保持 UTF-8 与中文注释**。注释解释「为什么这样写」，而不是复述代码。
- **改布局后跑一遍 `check_layouts.py`**。`layout_width` 这类属性缺失只在运行时炸，编译期一路绿灯。
- **改地图或界面后，附一张渲染截图**在 PR 里。

## 提交信息

用 `<type>: <subject>` 的形式，例如：

```
fix: 修复放大到 z19 时地图空白
feat: 轨迹页支持全览
docs: 补充坐标系说明
```

## 许可

提交的代码将按本仓库的 [MIT License](LICENSE) 发布。
