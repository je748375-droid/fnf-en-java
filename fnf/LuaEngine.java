package fnf;

import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.jse.JsePlatform;
import java.io.File;

public class LuaEngine {
    private Globals globals;
    private GamePanel game;

    public LuaEngine(File luaFile, GamePanel game) {
        this.game = game;
        if (!luaFile.exists()) return;

        globals = JsePlatform.standardGlobals();

        // --- Registrar funciones de Java para que Lua las use ---

        // playAnim("bf" o "dad", "nombre_animacion")
        globals.set("playAnim", new TwoArgFunction() {
            public LuaValue call(LuaValue charName, LuaValue animName) {
                if (charName.checkjstring().equals("bf") && game.boyfriend != null) {
                    game.boyfriend.playMatching(new String[]{animName.checkjstring(), "sing" + animName.checkjstring()}, true);
                } else if (charName.checkjstring().equals("dad") && game.opponent != null) {
                    game.opponent.playMatching(new String[]{animName.checkjstring(), "sing" + animName.checkjstring()}, true);
                }
                return LuaValue.NIL;
            }
        });

        // setProperty("curTime", 0) - Ejemplo de modificar variables
        globals.set("setProperty", new TwoArgFunction() {
            public LuaValue call(LuaValue key, LuaValue value) {
                if (key.checkjstring().equals("judgment")) {
                    game.judgment = value.checkjstring();
                }
                return LuaValue.NIL;
            }
        });

        // getProperty("curTime") - Leer variables del juego desde Lua
        globals.set("getProperty", new OneArgFunction() {
            public LuaValue call(LuaValue key) {
                if (key.checkjstring().equals("curTime")) {
                    return LuaValue.valueOf((int)game.songTimeMs);
                }
                return LuaValue.valueOf(0);
            }
        });

        // setJudgment("Texto")
        globals.set("setJudgment", new OneArgFunction() {
            public LuaValue call(LuaValue text) {
                game.judgment = text.checkjstring();
                return LuaValue.NIL;
            }
        });

        try {
            globals.loadfile(luaFile.getAbsolutePath()).call();
            System.out.println("Lua cargado exitosamente: " + luaFile.getName());
        } catch (Exception e) {
            System.err.println("Error al cargar Lua: " + e.getMessage());
        }
    }

    public void callUpdate() {
        if (globals == null) return;
        try {
            LuaValue func = globals.get("onUpdate");
            if (!func.isnil()) func.call();
        } catch (Exception ignored) {}
    }

    public void callEvent(String eventName, String v1, String v2) {
        if (globals == null) return;
        try {
            LuaValue func = globals.get("onEvent");
            if (!func.isnil()) func.call(LuaValue.valueOf(eventName), LuaValue.valueOf(v1), LuaValue.valueOf(v2));
        } catch (Exception ignored) {}
    }
}