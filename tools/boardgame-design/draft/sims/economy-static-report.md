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
    type: static
  turns: 20
out: economy-static-report.md
```

- 种子: 42
- 局数: 10000

## 结果

### rows

```yaml
- turn: 1
  stocks:
    token: 3
- turn: 2
  stocks:
    token: 6
- turn: 3
  stocks:
    token: 9
- turn: 4
  stocks:
    token: 12
- turn: 5
  stocks:
    token: 15
- turn: 6
  stocks:
    token: 18
- turn: 7
  stocks:
    token: 21
- turn: 8
  stocks:
    token: 24
- turn: 9
  stocks:
    token: 27
- turn: 10
  stocks:
    token: 30
- turn: 11
  stocks:
    token: 33
- turn: 12
  stocks:
    token: 36
- turn: 13
  stocks:
    token: 39
- turn: 14
  stocks:
    token: 42
- turn: 15
  stocks:
    token: 45
- turn: 16
  stocks:
    token: 48
- turn: 17
  stocks:
    token: 51
- turn: 18
  stocks:
    token: 54
- turn: 19
  stocks:
    token: 57
- turn: 20
  stocks:
    token: 60
```

### netFlow

```yaml
token: 3
```

### noSink

```yaml
[]
```

