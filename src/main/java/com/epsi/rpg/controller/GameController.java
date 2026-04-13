package com.epsi.rpg.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
public class GameController {

    private static final String PLAYER_ID = "playerId";
    private static final String NAME = "name";
    private static final String CLASS = "class";
    private static final String MODE = "mode";
    private static final String AUTO_LVL = "auto_lvl";
    private static final String MAX_HP = "max_hp";
    private static final String LEVEL = "level";

    private static final String WORLD_BOSS_BY_ID = "SELECT * FROM world_boss WHERE id = 1";
    private boolean isInit = false;

    private final JdbcTemplate db;

    public GameController(JdbcTemplate db) {
        this.db = db;
    }

    private void checkDb() {
        if (!isInit) {
            db.execute("CREATE TABLE IF NOT EXISTS players (" +
                    "id VARCHAR(255) PRIMARY KEY, " +
                    "name VARCHAR(100), " +
                    "class VARCHAR(50), " +
                    "hp INT, " +
                    "max_hp INT, " +
                    "level INT, " +
                    "xp INT, " +
                    "auto_lvl INT, " +
                    "mode VARCHAR(50), " +
                    "inv VARCHAR(500))");

            db.execute("CREATE TABLE IF NOT EXISTS world_boss (" +
                    "id INT PRIMARY KEY, " +
                    "name VARCHAR(255), " +
                    "hp INT, " +
                    "max_hp INT, " +
                    "level INT, " +
                    "sprite VARCHAR(10))");
            db.execute("MERGE INTO world_boss KEY(id) VALUES (1, 'LE MONOLITHE EPSI', 2000, 2000, 10, '👹')");

            db.execute("CREATE TABLE IF NOT EXISTS solo_enemies (" +
                    "player_id VARCHAR(255) PRIMARY KEY, " +
                    "name VARCHAR(255), " +
                    "hp INT, " +
                    "max_hp INT, " +
                    "level INT, " +
                    "sprite VARCHAR(10))");

            db.execute("CREATE TABLE IF NOT EXISTS game_logs (" +
                    "id INT AUTO_INCREMENT PRIMARY KEY, " +
                    "msg VARCHAR(500), " +
                    "ts TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            isInit = true;
            saveLog("Système RPG initialisé (XP Exponentielle activée).");
        }
    }

    @GetMapping("/hero/{id}")
    public Map<String, Object> getHero(@PathVariable String id) {
        checkDb();
        ensurePlayerExists(id);
        return internalGetState(id);
    }

    @GetMapping("/players")
    public List<Map<String, Object>> getAllPlayers() {
        checkDb();
        return db.queryForList("SELECT id, name, class, level, hp, max_hp FROM players");
    }

    @PostMapping("/hero/setup")
    public Map<String, Object> setupHero(@RequestBody Map<String, String> body) {
        checkDb();
        String id = body.get(PLAYER_ID);
        String name = body.get(NAME);
        String type = body.get(CLASS);
        String mode = body.get(MODE);
        if (mode != null && !mode.isBlank()) {
            db.update("UPDATE players SET name = ?, class = ?, mode = ? WHERE id = ?", name, type, mode, id);
        } else {
            db.update("UPDATE players SET name = ?, class = ? WHERE id = ?", name, type, id);
        }
        saveLog("Le héros " + name + " a commencé sa quête.");
        return internalGetState(id);
    }

    @GetMapping("/logs")
    public List<Map<String, Object>> getLogs() {
        checkDb();
        List<Map<String, Object>> rows = db.queryForList("SELECT msg, ts FROM game_logs ORDER BY ts");
        List<Map<String, Object>> res = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new HashMap<>();
            m.put("msg", r.get("MSG"));
            m.put("ts", r.get("TS"));
            res.add(m);
        }
        return res;
    }

    @PostMapping("/battle/attack")
    public Map<String, Object> attack(@RequestBody Map<String, String> body) {
        checkDb();
        String pid = body.get(PLAYER_ID);
        String mode = body.get(MODE);
        String targetId = body.get("targetId");
        int damage = 10 + new Random().nextInt(15);
        return processCombat(pid, mode, targetId, damage, true);
    }

    @PostMapping("/battle/auto-tick")
    public Map<String, Object> autoTick(@RequestBody Map<String, String> body) {
        checkDb();
        String pid = body.get(PLAYER_ID);
        Map<String, Object> p = db.queryForMap("SELECT " + AUTO_LVL + ", mode FROM players WHERE id = ?", pid);
        int autoLvl = ((Number) p.get(AUTO_LVL)).intValue();
        if (autoLvl <= 0)
            return internalGetState(pid);
        return processCombat(pid, (String) p.get("mode"), null, autoLvl * 5, false);
    }

    @PostMapping("/hero/heal")
    public Map<String, Object> heal(@RequestBody Map<String, String> body) {
        checkDb();
        String pid = body.get(PLAYER_ID);
        db.update("UPDATE players SET hp = max_hp WHERE id = ?", pid);
        saveLog("Système restauré pour " + pid.substring(0, 5));
        return internalGetState(pid);
    }

    @PostMapping("/hero/upgrade-auto")
    public ResponseEntity<String> upgradeAuto(@RequestBody Map<String, String> body) {
        checkDb();
        String pid = body.get(PLAYER_ID);
        Map<String, Object> p = db.queryForMap(
                "SELECT xp, " + AUTO_LVL + " FROM players WHERE id = ?",
                pid
        );
        int currentXp = ((Number) p.get("xp")).intValue();
        int currentAuto = ((Number) p.get(AUTO_LVL)).intValue();

        int cost = (int) Math.round(100 * Math.pow(1.3, currentAuto)); // Coût exponentiel de l'auto-attaque
        if (currentXp >= cost) {
            db.update("UPDATE players SET xp = xp - ?, auto_lvl = auto_lvl + 1 WHERE id = ?", cost, pid);
            saveLog("Auto-attaque améliorée au niveau " + (currentAuto + 1));
            return ResponseEntity.ok("OK");
        }
        return ResponseEntity.badRequest().body("Pas assez d'XP");
    }

    @PostMapping("/hero/use-item")
    public Map<String, Object> useItem(@RequestBody Map<String, Object> body) {
        checkDb();
        String pid = (String) body.get(PLAYER_ID);
        int idx = (int) body.get("itemIndex");
        Map<String, Object> p = db.queryForMap("SELECT inv FROM players WHERE id = ?", pid);
        List<String> inv = new ArrayList<>(Arrays.asList(((String) p.get("inv")).split(",")));

        if (idx < inv.size()) {
            String item = inv.get(idx);
            if (item.contains("🧪"))
                db.update("UPDATE players SET hp = max_hp WHERE id = ?", pid);
            if (item.contains("🛡️"))
                db.update("UPDATE players SET max_hp = max_hp + 50, hp = hp + 50 WHERE id = ?", pid);
            inv.remove(idx);
            db.update("UPDATE players SET inv = ? WHERE id = ?", String.join(",", inv), pid);
        }
        return internalGetState(pid);
    }

    private Map<String, Object> processCombat(String pid, String mode, String targetId, int dmg, boolean riposte) {
        Map<String, Object> player = db.queryForMap("SELECT name, hp, level FROM players WHERE id = ?", pid);
        String pName = (String) player.get("name");

        if (((Number) player.get("hp")).intValue() <= 0)
            return internalGetState(pid);

        if ("PVP".equals(mode) && targetId != null) {
            db.update("UPDATE players SET hp = hp - ? WHERE id = ?", dmg, targetId);
            saveLog("[PVP] " + pName + " attaque Player_" + targetId.substring(0, 4));
        } else if ("COOP".equals(mode)) {
            handleCoop(pid, dmg, riposte);
        } else { // SOLO
            handleSolo(pid, dmg, riposte);
        }
        return internalGetState(pid);
    }

    private void handleCoop(String pid, int dmg, boolean riposte) {
        Map<String, Object> boss = db.queryForMap(WORLD_BOSS_BY_ID);
        int bhp = ((Number) boss.get("hp")).intValue() - dmg;

        if (bhp <= 0) {
            int nLvl = ((Number) boss.get(LEVEL)).intValue() + 1;
            int nHp = (int) (((Number) boss.get(MAX_HP)).intValue() * 1.25);

            db.update("UPDATE world_boss SET hp = ?, max_hp = ?, level = ? WHERE id = 1", nHp, nHp, nLvl);
            db.update("UPDATE players SET xp = xp + (" + LEVEL + " * 20) WHERE id = ?", pid);
            saveLog("Boss mondial terrassé ! Difficulté augmentée.");
        } else {
            db.update("UPDATE world_boss SET hp = ? WHERE id = 1", bhp);
            if (riposte) {
                db.update("UPDATE players SET hp = hp - 12 WHERE id = ?", pid);
            }
        }
    }

    private void handleSolo(String pid, int dmg, boolean riposte) {
        Map<String, Object> enemy = db.queryForMap("SELECT * FROM solo_enemies WHERE player_id = ?", pid);
        int ehp = ((Number) enemy.get("hp")).intValue() - dmg;

        if (ehp <= 0) {
            int nLvl = ((Number) enemy.get(LEVEL)).intValue() + 1;
            db.update("UPDATE players SET xp = xp + (30 + " + LEVEL + " * 5) WHERE id = ?", pid);
            spawnSoloEnemy(pid, nLvl);
        } else {
            db.update("UPDATE solo_enemies SET hp = ? WHERE player_id = ?", ehp, pid);
            if (riposte) {
                int rDmg = 5 + (((Number) enemy.get(LEVEL)).intValue() / 2);
                db.update("UPDATE players SET hp = hp - ? WHERE id = ?", rDmg, pid);
            }
        }
    }

    private void spawnSoloEnemy(String pid, int level) {
        String name = (level % 10 == 0) ? "INSTANCE BOSS #" + (level / 10) : "Processus Malveillant";
        String sprite = (level % 10 == 0) ? "👹" : "👾";
        int hp = (int) (60 * Math.pow(1.15, level)); // HP ennemis exponentiels
        db.update("UPDATE solo_enemies SET name = ?, hp = ?, max_hp = ?, level = ?, sprite = ? WHERE player_id = ?",
                name, hp, hp, level, sprite, pid);
    }

    private void ensurePlayerExists(String id) {
        if (db.queryForList("SELECT id FROM players WHERE id = ?", id).isEmpty()) {
            db.update(
                    "INSERT INTO players (id, name, class, hp, max_hp, level, xp, auto_lvl, mode, inv) VALUES (?, 'Invité', 'Guerrier', 100, 100, 1, 0, 0, 'SOLO', '🧪,🛡️')",
                    id);
            db.update(
                    "INSERT INTO solo_enemies (player_id, name, hp, max_hp, level, sprite) VALUES (?, 'Bug Racine', 80, 80, 1, '👾')",
                    id);
        }
    }

    private Map<String, Object> internalGetState(String pid) {
        Map<String, Object> p = db.queryForMap("SELECT * FROM players WHERE id = ?", pid);

        // --- LOGIQUE XP EXPONENTIELLE ---
        int xp = ((Number) p.get("xp")).intValue();
        int lvl = ((Number) p.get(LEVEL)).intValue();
        int nextLevelXp = (int) (100 * Math.pow(1.4, lvl - 1)); // Seuil exponentiel

        if (xp >= nextLevelXp) {
            db.update(
                    "UPDATE players SET level = level + 1, xp = xp - ?, hp = max_hp + 30, max_hp = max_hp + 30 WHERE id = ?",
                    nextLevelXp, pid);
            saveLog("Montée de niveau ! Niveau " + (lvl + 1));
            return internalGetState(pid); // Re-vérifie si plusieurs niveaux sont gagnés
        }

        String mode = (String) p.get("mode");
        Map<String, Object> e;
        try {
            e = mode.equals("COOP") ? db.queryForMap(WORLD_BOSS_BY_ID)
                    : db.queryForMap("SELECT * FROM solo_enemies WHERE player_id = ?", pid);
        } catch (Exception ex) {
            e = db.queryForMap(WORLD_BOSS_BY_ID);
        }

        Map<String, Object> res = new HashMap<>();
        Map<String, Object> pData = new HashMap<>();
        pData.put("name", p.get("name"));
        pData.put("hp", p.get("hp"));
        pData.put("maxHp", p.get(MAX_HP));
        pData.put(LEVEL, p.get(LEVEL));
        pData.put("xp", p.get("xp"));
        pData.put(CLASS, p.get(CLASS));
        pData.put("nextLevelXp", nextLevelXp); // Envoyé au front pour la barre
        pData.put("autoAttackLevel", p.get(AUTO_LVL));
        pData.put("mode", mode);

        String rawInv = (String) p.get("inv");
        List<String> items = Arrays.stream(rawInv.split(",")).filter(s -> !s.trim().isEmpty())
                .toList();
        pData.put("inventory", items);

        Map<String, Object> eData = new HashMap<>();
        eData.put("name", e.get("name"));
        eData.put("hp", e.get("hp"));
        eData.put(MAX_HP, e.get(MAX_HP));
        eData.put("sprite", e.get("sprite"));
        eData.put(LEVEL, e.get(LEVEL));

        res.put("player", pData);
        res.put("enemy", eData);
        return res;
    }

    private void saveLog(String m) {
        db.update("INSERT INTO game_logs (msg) VALUES (?)", m);
    }

    @PostMapping("/hero/reset")
    public void reset() {
        isInit = false;
        db.execute("DROP TABLE IF EXISTS players");
        db.execute("DROP TABLE IF EXISTS world_boss");
        db.execute("DROP TABLE IF EXISTS solo_enemies");
        db.execute("DROP TABLE IF EXISTS game_logs");
        checkDb();
    }
}
