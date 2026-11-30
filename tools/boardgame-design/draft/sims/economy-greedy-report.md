# economy 模拟报告

## 配置

```yaml
game: ../game.yaml
sim: economy
from: subsystems.economy
seed: 42
runs: 10000
overrides:
  policy:
    type: greedy
  turns: 20
out: economy-greedy-report.md
```

- 种子: 42
- 局数: 10000

## 结果

| 指标 | 值 |
| --- | --- |
| stalled | false |
| totalVp | 20 |

### rows

```yaml
- turn: 1
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 2
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 3
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 4
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 5
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 6
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 7
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 8
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 9
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 10
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 11
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 12
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 13
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 14
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 15
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 16
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 17
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 18
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 19
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
- turn: 20
  stocks:
    token: 0
  actionsTaken:
    - spend
  vp: 1
```

### stallFromTurn

```yaml
undefined```

### noSink

```yaml
[]
```

