<script setup lang="ts">
import { THRONE_HERO_CODEX } from '@/constants/throneHeroes'
</script>

<template>
  <div class="throne-hero-codex">
    <article
      v-for="hero in THRONE_HERO_CODEX"
      :key="hero.id"
      class="codex-hero-card"
      :style="{ '--hero': hero.color }"
    >
      <header class="codex-head">
        <span class="codex-portrait">
          <img :src="hero.portrait" :alt="hero.name" />
        </span>
        <div class="codex-title">
          <h3>{{ hero.name }}</h3>
          <p>{{ hero.role }} · HP {{ hero.maxHp }}</p>
        </div>
      </header>

      <p class="codex-desc">{{ hero.description }}</p>
      <p class="codex-defense">{{ hero.defense }}</p>

      <section class="codex-section">
        <h4>专属骰面</h4>
        <div class="codex-dice-list">
          <div v-for="face in hero.diceFaces" :key="face.name" class="codex-die">
            <img :src="face.art" :alt="face.name" />
            <div>
              <strong>{{ face.name }}</strong>
              <small>{{ face.values.join(' / ') }} 点 · ×{{ face.values.length }}</small>
            </div>
          </div>
        </div>
      </section>

      <section class="codex-section">
        <h4>技能</h4>
        <ul class="codex-skills">
          <li v-for="skill in hero.skills" :key="skill.name">
            <span class="codex-level" title="技能等级 I">I</span>
            <div class="codex-skill-head">
              <strong>{{ skill.name }}</strong>
              <span class="codex-need">{{ skill.requirement }}</span>
            </div>
            <small>{{ skill.description }}</small>
            <small class="codex-upgrade">升级：{{ skill.upgraded }}</small>
          </li>
        </ul>
      </section>

      <section class="codex-section">
        <h4>专属指示物</h4>
        <div class="codex-tokens">
          <div
            v-for="token in hero.tokens"
            :key="token.name"
            class="codex-token"
            :class="token.debuff ? 'debuff' : 'buff'"
          >
            <span class="codex-token-icon">
              <img v-if="token.art" :src="token.art" :alt="token.name" />
              <template v-else>{{ token.glyph }}</template>
            </span>
            <div>
              <strong>{{ token.name }}</strong>
              <small>{{ token.description }}</small>
            </div>
          </div>
        </div>
      </section>
    </article>
  </div>
</template>

<style scoped lang="scss">
.throne-hero-codex {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 14px;
}
.codex-hero-card {
  padding: 14px;
  border: 1px solid var(--line);
  border-top: 3px solid var(--hero);
  border-radius: 12px;
  background: var(--surface-1);
}
.codex-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.codex-portrait {
  flex: none;
  width: 52px;
  height: 52px;
  border: 1px solid var(--hero);
  border-radius: 10px;
  overflow: hidden;
  background: var(--surface-2);

  img { width: 100%; height: 100%; object-fit: cover; }
}
.codex-title {
  h3 {
    margin: 0;
    font-size: 18px;
    color: var(--hero);
  }
  p {
    margin: 3px 0 0;
    font-size: 12px;
    color: var(--muted);
  }
}
.codex-desc,
.codex-defense {
  margin: 10px 0 0;
  font-size: 13px;
  line-height: 1.7;
}
.codex-defense {
  padding: 8px 10px;
  border-left: 3px solid var(--hero);
  border-radius: 6px;
  background: var(--surface-2);
  color: var(--muted);
}
.codex-section {
  margin-top: 14px;

  h4 {
    margin: 0 0 7px;
    font-size: 12px;
    letter-spacing: 0.5px;
    color: var(--color-primary);
  }
}
.codex-dice-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}
.codex-die {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 5px 7px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);

  img { width: 30px; height: 30px; object-fit: contain; }
  strong { display: block; font-size: 12px; }
  small { display: block; font-size: 11px; color: var(--muted); }
}
.codex-skills {
  margin: 0;
  padding: 0;
  list-style: none;

  li {
    position: relative;
    padding: 6px 30px 7px 0;
    border-top: 1px dashed var(--line);

    strong { font-size: 13px; }
    small { display: block; margin-top: 2px; font-size: 11px; line-height: 1.6; color: var(--muted); }
    .codex-upgrade { color: var(--hero); }
  }
}
.codex-level {
  position: absolute;
  top: 6px;
  right: 0;
  min-width: 22px;
  padding: 1px 5px;
  border: 1px solid var(--color-primary);
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--color-primary);
  font-size: 10px;
  font-weight: 800;
  text-align: center;
}
.codex-need {
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--muted);
  font-size: 11px;
}
.codex-tokens {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.codex-token {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 5px 7px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);

  &.debuff { border-left: 3px solid var(--danger); }
  &.buff { border-left: 3px solid var(--ok); }
  strong { display: block; font-size: 12px; }
  small { display: block; margin-top: 2px; font-size: 11px; line-height: 1.5; color: var(--muted); }
}
.codex-token-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--surface-3);
  font-size: 10px;
  overflow: hidden;

  img { width: 100%; height: 100%; object-fit: contain; }
}
</style>
