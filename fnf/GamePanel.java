    package fnf;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.sound.sampled.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GamePanel extends JPanel implements ActionListener {
    static final int WIDTH = 650, HEIGHT = 720, TARGET_Y = 100, NOTE_SIZE = 60;
    static final double PIXELS_PER_MS = 0.65;
    static final int[] LANE_X = {145, 235, 325, 415};
    static final Color[] LANE_COLORS = {new Color(194,75,153), Color.CYAN, new Color(18,250,5), new Color(249,57,63)};
    static final String[] ARROWS = {"\u2190", "\u2193", "\u2191", "\u2192"};
    
    private static final String[] DIRECTIONS = {"LEFT", "DOWN", "UP", "RIGHT"};
    private static final String[] BF_ANIMS = {"singLEFT", "singDOWN", "singUP", "singRIGHT"};
    private static final String[] DAD_ANIMS = {"singLEFT", "singDOWN", "singUP", "singRIGHT"};

    class ChartNote {
        long timeMs, sustainMs;
        int lane;
        boolean opponent, spawned;
        ChartNote(long timeMs, int lane, long sustainMs, boolean opponent) {
            this.timeMs = timeMs; this.lane = lane; this.sustainMs = sustainMs; this.opponent = opponent;
        }
    }
    class ActiveNote {
        int lane; long targetTimeMs, sustainMs; double y; boolean hit;
        ActiveNote(int lane, long targetTimeMs, long sustainMs) {
            this.lane = lane; this.targetTimeMs = targetTimeMs; this.sustainMs = sustainMs; this.y = HEIGHT;
        }
    }
    
    class ChartEvent {
        long timeMs;
        String name;
        String value1, value2;
        boolean triggered;
        ChartEvent(long timeMs, String name, String value1, String value2) {
            this.timeMs = timeMs; this.name = name; this.value1 = value1; this.value2 = value2;
        }
    }

    ArrayList<ActiveNote> activeNotes = new ArrayList<ActiveNote>();
    ArrayList<ChartNote> chartData = new ArrayList<ChartNote>();
    ArrayList<ChartEvent> eventData = new ArrayList<ChartEvent>();
    
    Timer timer;
    long songTimeMs = 0, lastFrameTime = 0;
    int score = 0, combo = 0;
    String judgment = "", songName = "Sin audio (usando reloj interno)";
    boolean editorMode = false;
    boolean[] keyHeld = new boolean[4];
    Clip audioClip;
    JButton btnToggleEditor, btnLoadAudio, btnClearChart, btnSaveJson, btnLoadJson, btnRestart;
    
    JButton btnSeekBack, btnSeekFwd, btnPlayPause, btnOpponentToggle;
    boolean editorOpponentMode = false;
    boolean editorPaused = false;

    SparrowSprite boyfriend, opponent;
    LuaEngine luaEngine;

    // --- Variables para los Eventos Visuales ---
    float currentZoom = 1.0f;
    float targetZoom = 1.0f;
    float flashAlpha = 0f;
    String currentText = "";
    float textAlpha = 0f;

    public GamePanel() {
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setBackground(new Color(25,25,35));
        setLayout(null);
        setFocusable(true);
        addKeyListener(new MyKeyAdapter());
        
        setupMouseForEditor();
        setupButtons();
        loadDefaultChart();
        autoLoadDefaultFiles();
        startGame();
        
        SwingUtilities.invokeLater(() -> requestFocusInWindow());
    }

    private void setupButtons() {
        btnToggleEditor = createButton("Modo: JUGAR",15,625,115);
        btnToggleEditor.addActionListener(e -> { 
            editorMode=!editorMode; 
            btnToggleEditor.setText(editorMode?"Modo: EDITOR":"Modo: JUGAR"); 
            btnToggleEditor.setBackground(editorMode?new Color(220,120,20):new Color(60,60,80)); 
            toggleEditorUI();
            restartSong(); 
            requestFocusInWindow(); 
        });
        
        btnLoadAudio = createButton("Cargar .wav",138,625,98); btnLoadAudio.setBackground(new Color(40,110,160));
        btnLoadAudio.addActionListener(e -> { chooseAudioFile(); requestFocusInWindow(); });
        
        btnClearChart = createButton("Limpiar",244,625,78);
        btnClearChart.addActionListener(e -> { chartData.clear(); eventData.clear(); activeNotes.clear(); judgment="Chart vaciado"; requestFocusInWindow(); });
        
        btnSaveJson = createButton("Guardar .json",330,625,108); btnSaveJson.setBackground(new Color(46,125,50));
        btnSaveJson.addActionListener(e -> { saveChartToJson(); requestFocusInWindow(); });
        
        btnLoadJson = createButton("Cargar .json",446,625,105); btnLoadJson.setBackground(new Color(106,27,154));
        btnLoadJson.addActionListener(e -> { chooseJsonFile(); requestFocusInWindow(); });
        
        btnRestart = createButton("Reiniciar",559,625,76);
        btnRestart.addActionListener(e -> { restartSong(); requestFocusInWindow(); });
        
        add(btnToggleEditor); add(btnLoadAudio); add(btnClearChart); add(btnSaveJson); add(btnLoadJson); add(btnRestart);

        btnSeekBack = createButton("-1s", 15, 580, 45);
        btnSeekBack.addActionListener(e -> seekTime(-1000));
        btnSeekFwd = createButton("+1s", 65, 580, 45);
        btnSeekFwd.addActionListener(e -> seekTime(1000));
        btnPlayPause = createButton("Pausa", 115, 580, 60);
        btnPlayPause.setBackground(new Color(200, 150, 50));
        btnPlayPause.addActionListener(e -> togglePause());
        btnOpponentToggle = createButton("Nota: JUGADOR", 180, 580, 110);
        btnOpponentToggle.setBackground(new Color(80, 80, 100));
        btnOpponentToggle.addActionListener(e -> { 
            editorOpponentMode = !editorOpponentMode; 
            btnOpponentToggle.setText(editorOpponentMode ? "Nota: RIVAL" : "Nota: JUGADOR");
            btnOpponentToggle.setBackground(editorOpponentMode ? new Color(150, 50, 50) : new Color(80, 80, 100));
            requestFocusInWindow();
        });
        
        add(btnSeekBack); add(btnSeekFwd); add(btnPlayPause); add(btnOpponentToggle);
        toggleEditorUI();
    }

    private void toggleEditorUI() {
        btnSeekBack.setVisible(editorMode);
        btnSeekFwd.setVisible(editorMode);
        btnPlayPause.setVisible(editorMode);
        btnOpponentToggle.setVisible(editorMode);
    }

    private JButton createButton(String text, int x, int y, int w) {
        JButton b = new JButton(text); b.setBounds(x,y,w,35); b.setFocusable(false);
        b.setBackground(new Color(60,60,80)); b.setForeground(Color.WHITE); b.setFont(new Font("Arial",Font.BOLD,11)); return b;
    }

    private void setupMouseForEditor() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!editorMode || !SwingUtilities.isRightMouseButton(e)) return;
                int lane = -1;
                for (int i = 0; i < 4; i++) {
                    if (e.getX() >= LANE_X[i] && e.getX() <= LANE_X[i] + NOTE_SIZE) { lane = i; break; }
                }
                if (lane != -1) {
                    ChartNote toRemove = null; long minDiff = 600;
                    for (ChartNote cn : chartData) {
                        long diff = Math.abs(cn.timeMs - songTimeMs);
                        if (cn.lane == lane && diff < minDiff) { minDiff = diff; toRemove = cn; }
                    }
                    if (toRemove != null) { chartData.remove(toRemove); judgment = "Nota eliminada"; }
                }
            }
        });
    }

    private void seekTime(long delta) {
        songTimeMs = Math.max(0, songTimeMs + delta);
        if (audioClip != null) audioClip.setMicrosecondPosition(songTimeMs * 1000);
        requestFocusInWindow();
    }

    private void togglePause() {
        editorPaused = !editorPaused;
        btnPlayPause.setText(editorPaused ? "Reanudar" : "Pausa");
        if (audioClip != null) {
            if (editorPaused) audioClip.stop();
            else audioClip.start();
        }
        requestFocusInWindow();
    }

    private void autoLoadDefaultFiles() {
        File wav = new File("cancion.wav"); if (!wav.exists()) wav = new File("Inst.wav");
        if (wav.exists()) loadAudio(wav);
        
        File json = new File("chart.json"); if (json.exists()) loadChartFromJson(json);
        
        File evJson = new File("events.json"); if (evJson.exists()) loadEventsFromJson(evJson);
        
        File bfPng = new File("bf.png"); File bfXml = new File("bf.xml");
        if (!bfPng.exists()) bfPng = new File("BF_Singularity.png");
        if (!bfXml.exists()) bfXml = new File("BF_Singularity.xml");
        if (!bfPng.exists()) bfPng = new File("blackandwhite_bf.png");
        if (!bfXml.exists()) bfXml = new File("blackandwhite_bf.xml");
        loadCharacter("Boyfriend", bfPng, bfXml, true);
        
        File dadPng = new File("dad.png"); File dadXml = new File("dad.xml");
        if (!dadPng.exists()) dadPng = new File("presingularity.png");
        if (!dadXml.exists()) dadXml = new File("presingularity.xml");
        loadCharacter("Oponente", dadPng, dadXml, false);
        
        File luaFile = new File("script.lua");
        if (luaFile.exists()) luaEngine = new LuaEngine(luaFile, this);
    }

    private void loadEventsFromJson(File file) {
        try {
            String content = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\\[\\s*([0-9.]+)\\s*,\\s*\\[\\s*\\[\\s*\"([^\"]+)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*\\]\\s*\\]\\s*\\]").matcher(content);
            while(m.find()) {
                long time = (long)Double.parseDouble(m.group(1));
                eventData.add(new ChartEvent(time, m.group(2), m.group(3), m.group(4)));
            }
            eventData.sort(Comparator.comparingLong(e -> e.timeMs));
            judgment = "Eventos cargados: " + eventData.size();
        } catch (Exception ex) {
            judgment = "Error al leer events.json";
        }
    }

    private void loadCharacter(String label, File png, File xml, boolean player) {
        if (!png.isFile() || !xml.isFile()) return;
        try {
            SparrowSprite sprite = new SparrowSprite(png, xml);
            sprite.setIdlePrefix("idle");
            if (player) boyfriend = sprite; else opponent = sprite;
        } catch (Exception ex) { judgment = "Error " + label + ": " + ex.getMessage(); }
    }

    private void chooseAudioFile() {
        JFileChooser c = new JFileChooser("."); c.setDialogTitle("Selecciona una canción (.wav)");
        c.setFileFilter(new FileNameExtensionFilter("Audio WAV (*.wav)","wav"));
        if (c.showOpenDialog(this)==JFileChooser.APPROVE_OPTION) { loadAudio(c.getSelectedFile()); restartSong(); }
    }
    
    private void loadAudio(File file) {
        try {
            if (audioClip!=null) { audioClip.stop(); audioClip.close(); }
            AudioInputStream stream=AudioSystem.getAudioInputStream(file); audioClip=AudioSystem.getClip(); audioClip.open(stream);
            songName=file.getName(); judgment="Audio cargado!";
        } catch(Exception ex) { judgment="Error: usa .WAV PCM 16-bit"; songName="Error al cargar audio"; }
    }
    
    private void chooseJsonFile() {
        JFileChooser c=new JFileChooser("."); c.setDialogTitle("Selecciona un chart de FNF (.json)");
        c.setFileFilter(new FileNameExtensionFilter("Chart FNF JSON (*.json)","json"));
        if(c.showOpenDialog(this)==JFileChooser.APPROVE_OPTION) loadChartFromJson(c.getSelectedFile());
    }

    private void loadDefaultChart() {
        chartData.clear(); eventData.clear(); int[] pattern={0,1,2,3,2,1,0,0,3,3,1,2,0,3,1,2};
        for(int i=0;i<pattern.length;i++) chartData.add(new ChartNote(1500+i*400L,pattern[i],0,false));
    }
    
    public void startGame() {
        lastFrameTime=System.currentTimeMillis();
        if(audioClip!=null){audioClip.setMicrosecondPosition(0);audioClip.start();}
        timer=new Timer(10,this);timer.start();
    }
    
    public void restartSong() {
        songTimeMs=0;lastFrameTime=System.currentTimeMillis();score=0;combo=0;judgment="";activeNotes.clear();
        editorPaused = false; if(btnPlayPause != null) btnPlayPause.setText("Pausa");
        
        currentZoom = 1.0f; targetZoom = 1.0f; flashAlpha = 0f; textAlpha = 0f; currentText = "";
        
        for(ChartNote n:chartData)n.spawned=false;
        for(ChartEvent e:eventData)e.triggered=false;
        if(audioClip!=null){audioClip.stop();audioClip.setMicrosecondPosition(0);audioClip.start();}
        if(boyfriend!=null)boyfriend.playIdle();
        if(opponent!=null)opponent.playIdle();
    }

    @Override public void actionPerformed(ActionEvent e) {
        long now=System.currentTimeMillis();
        if(audioClip!=null && audioClip.isRunning() && !editorPaused) {
            songTimeMs=audioClip.getMicrosecondPosition()/1000L;
        } else if (!editorPaused || !editorMode) {
            songTimeMs+=(now-lastFrameTime);
        }
        lastFrameTime=now;
        
        long travel=(long)((HEIGHT-TARGET_Y)/PIXELS_PER_MS);
        
        if(!editorMode) {
            for(ChartNote cn:chartData) {
                if(cn.opponent && !cn.spawned && songTimeMs>=cn.timeMs) {
                    cn.spawned=true; playDirection(opponent,cn.lane,DAD_ANIMS);
                } else if(!cn.opponent && !cn.spawned && songTimeMs>=cn.timeMs-travel) {
                    cn.spawned=true; activeNotes.add(new ActiveNote(cn.lane,cn.timeMs,cn.sustainMs));
                }
            }
            
            for(ChartEvent ev : eventData) {
                if (!ev.triggered && songTimeMs >= ev.timeMs) {
                    ev.triggered = true;
                    executeEvent(ev);
                }
            }
        }
        
        Iterator<ActiveNote> it=activeNotes.iterator();
        while(it.hasNext()) {
            ActiveNote n=it.next(); long diff=n.targetTimeMs-songTimeMs; n.y=TARGET_Y+diff*PIXELS_PER_MS;
            double tail=n.y+n.sustainMs*PIXELS_PER_MS;
            if(tail < -NOTE_SIZE) { if(!n.hit&&!editorMode){combo=0;judgment="MISS!";} it.remove(); }
        }
        
        if (currentZoom != targetZoom) {
            currentZoom += (targetZoom - currentZoom) * 0.05f;
            if (Math.abs(currentZoom - targetZoom) < 0.01f) currentZoom = targetZoom;
        }
        if (flashAlpha > 0f) flashAlpha -= 0.05f;
        if (textAlpha > 0f) textAlpha -= 0.005f;

        if (luaEngine != null) luaEngine.callUpdate();
        
        if(boyfriend!=null)boyfriend.update(); if(opponent!=null)opponent.update();
        repaint();
    }

    private void executeEvent(ChartEvent ev) {
        if (ev.name.equalsIgnoreCase("FadeText")) {
            currentText = ev.value1;
            textAlpha = 1.0f;
        } else if (ev.name.equalsIgnoreCase("Set Cam Zoom")) {
            try { targetZoom = Float.parseFloat(ev.value1); } catch(Exception ignored){}
        } else if (ev.name.equalsIgnoreCase("Flash Camera")) {
            flashAlpha = 1.0f;
        }
        
        if (luaEngine != null) {
            luaEngine.callEvent(ev.name, ev.value1, ev.value2);
        }
    }

    private void playDirection(SparrowSprite sprite,int lane,String[] names) {
        if(sprite==null||lane<0||lane>3)return;
        String direction = DIRECTIONS[lane];
        sprite.playMatching(new String[]{names[lane], "NOTE "+direction, "note "+direction,
                "sing"+direction, "sing "+direction, direction}, true);
    }

    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g); Graphics2D g2=(Graphics2D)g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        
        g2.translate(WIDTH/2, HEIGHT/2);
        g2.scale(currentZoom, currentZoom);
        g2.translate(-WIDTH/2, -HEIGHT/2);

        if(opponent!=null) opponent.draw(g2,8,245,125,230);
        if(boyfriend!=null) boyfriend.draw(g2,515,245,125,230);
        
        for(int i=0;i<4;i++) {
            g2.setColor(keyHeld[i]?LANE_COLORS[i]:Color.DARK_GRAY);g2.fillRoundRect(LANE_X[i],TARGET_Y,NOTE_SIZE,NOTE_SIZE,15,15);
            g2.setColor(LANE_COLORS[i]);g2.setStroke(new BasicStroke(3));g2.drawRoundRect(LANE_X[i],TARGET_Y,NOTE_SIZE,NOTE_SIZE,15,15);
            g2.setColor(Color.WHITE);g2.setFont(new Font("SansSerif",Font.BOLD,28));g2.drawString(ARROWS[i],LANE_X[i]+16,TARGET_Y+40);
        }
        
        for(ActiveNote n:activeNotes)if(!n.hit) {
            if(n.sustainMs>0){Color c=LANE_COLORS[n.lane];g2.setColor(new Color(c.getRed(),c.getGreen(),c.getBlue(),130));g2.fillRoundRect(LANE_X[n.lane]+20,(int)n.y+NOTE_SIZE/2,20,(int)(n.sustainMs*PIXELS_PER_MS),10,10);}
            g2.setColor(LANE_COLORS[n.lane]);g2.fillRoundRect(LANE_X[n.lane],(int)n.y,NOTE_SIZE,NOTE_SIZE,15,15);
            g2.setColor(Color.WHITE);g2.setFont(new Font("SansSerif",Font.BOLD,28));g2.drawString(ARROWS[n.lane],LANE_X[n.lane]+16,(int)n.y+40);
        }
        
        g2.setColor(Color.WHITE);g2.setFont(new Font("Arial",Font.BOLD,16));
        g2.drawString("Score: "+score+"  |  Combo: "+combo,20,30);
        g2.drawString("Tiempo: "+String.format("%.2f",songTimeMs/1000.0)+"s  |  Notas: "+chartData.size(),20,52);
        g2.setColor(Color.CYAN);g2.drawString("Pista: "+songName,20,74);
        
        if(editorMode){
            int tlY = 540, tlH = 30;
            g2.setColor(new Color(40,40,50)); g2.fillRect(0, tlY, WIDTH, tlH);
            g2.setColor(Color.GRAY); g2.drawRect(0, tlY, WIDTH-1, tlH-1);
            long viewRange = 4000;
            long startTime = songTimeMs - viewRange / 2;
            g2.setColor(Color.WHITE); g2.drawLine(WIDTH/2, tlY, WIDTH/2, tlY+tlH);
            
            for(ChartNote cn : chartData) {
                if(cn.timeMs >= startTime && cn.timeMs <= startTime + viewRange) {
                    int x = (int)(((cn.timeMs - startTime) / (double)viewRange) * WIDTH);
                    int y = tlY + 3 + (cn.lane * 6);
                    g2.setColor(cn.opponent ? new Color(200,50,50) : LANE_COLORS[cn.lane]);
                    g2.fillRect(x-3, y, 6, 6);
                }
            }
            g2.setColor(Color.ORANGE);g2.setFont(new Font("Arial",Font.BOLD,13));
            g2.drawString("EDITOR: Flechas/DFJK o Z X ' . | Clic Der: Borrar",15, 525);
        }
        
        g2.setColor(Color.YELLOW);g2.setFont(new Font("Arial",Font.BOLD,24));g2.drawString(judgment,245,220);
        
        if (textAlpha > 0) {
            g2.setColor(new Color(1f, 1f, 1f, textAlpha));
            g2.setFont(new Font("Arial", Font.BOLD, 32));
            FontMetrics fm = g2.getFontMetrics();
            int textX = (WIDTH - fm.stringWidth(currentText)) / 2;
            g2.drawString(currentText, textX, HEIGHT / 2 - 50);
        }

        if (flashAlpha > 0) {
            g2.setColor(new Color(1f, 1f, 1f, flashAlpha));
            g2.fillRect(0, 0, WIDTH, HEIGHT);
        }
        
        g2.dispose();
    }

    private void checkHit(int lane) {
        if(editorMode){
            chartData.add(new ChartNote(songTimeMs, lane, 0, editorOpponentMode));
            ActiveNote v=new ActiveNote(lane, songTimeMs, 0); v.y=TARGET_Y; activeNotes.add(v);
            judgment = "Grabada " + (editorOpponentMode ? "RIVAL" : "JUGADOR"); 
            return;
        }
        for(ActiveNote n:activeNotes) if(!n.hit && n.lane==lane) {
            long diff=Math.abs(n.targetTimeMs-songTimeMs);
            if(diff<=160){
                n.hit=true;
                combo++;
                playDirection(boyfriend,lane,BF_ANIMS);
                if(diff<=45){score+=350;judgment="SICK!!";}
                else if(diff<=95){score+=200;judgment="GOOD!";}
                else{score+=100;judgment="BAD";}
                return;
            }
        }
    }    private void saveChartToJson() {
        chartData.sort(Comparator.comparingLong(n->n.timeMs));
        eventData.sort(Comparator.comparingLong(e->e.timeMs));
        try(PrintWriter out=new PrintWriter(new OutputStreamWriter(new FileOutputStream("chart.json"),StandardCharsets.UTF_8))) {
            out.println("{");out.println("  \"song\": {");out.println("    \"song\": \"CustomSong\",");out.println("    \"bpm\": 120,");out.println("    \"needsVoices\": false,");out.println("    \"speed\": 2.0,");
            out.println("    \"events\": [");
            boolean firstEv = true;
            for(ChartEvent ev : eventData) {
                if(!firstEv) out.println(",");
                out.print("      [" + ev.timeMs + ", [[\"" + ev.name + "\", \"" + ev.value1 + "\", \"" + ev.value2 + "\"]]]");
                firstEv = false;
            }
            out.println(); out.println("    ],");
            out.println("    \"notes\": [");
            out.println("      {\"mustHitSection\": true, \"sectionNotes\": [");
            boolean first=true;
            for(ChartNote n:chartData)if(!n.opponent){if(!first)out.println(",");out.print("        ["+n.timeMs+", "+n.lane+", "+n.sustainMs+"]");first=false;}
            out.println();out.println("      ]},");out.println("      {\"mustHitSection\": false, \"sectionNotes\": [");first=true;
            for(ChartNote n:chartData)if(n.opponent){if(!first)out.println(",");out.print("        ["+n.timeMs+", "+(n.lane+4)+", "+n.sustainMs+"]");first=false;}
            out.println();out.println("      ]}");out.println("    ]");out.println("  }");out.println("}");judgment="Guardado: chart.json";
        }catch(IOException ex){judgment="Error al guardar JSON";}
    }

    private void loadChartFromJson(File file) {
        try {
            String content=new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
            ArrayList<ChartNote> loaded=new ArrayList<ChartNote>();
            ArrayList<ChartEvent> loadedEvents=new ArrayList<ChartEvent>();
            
            int evIdx = content.indexOf("\"events\"");
            if (evIdx != -1) {
                int arrStart = content.indexOf('[', evIdx);
                int arrEnd = content.indexOf(']', arrStart);
                int depth = 0;
                for(int i=arrStart; i<content.length(); i++) {
                    char c = content.charAt(i);
                    if(c == '[') depth++;
                    else if(c == ']' && --depth == 0) { arrEnd = i; break; }
                }
                if(arrEnd > arrStart) {
                    String evBlock = content.substring(arrStart, arrEnd);
                    Matcher m = Pattern.compile("\\[\\s*([0-9.]+)\\s*,\\s*\\[\\s*\\[\\s*\"([^\"]+)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*\\]\\s*\\]\\s*\\]").matcher(evBlock);
                    while(m.find()) {
                        long time = (long)Double.parseDouble(m.group(1));
                        loadedEvents.add(new ChartEvent(time, m.group(2), m.group(3), m.group(4)));
                    }
                }
            }

            int idx=0;
            while((idx=content.indexOf("\"sectionNotes\"",idx))!=-1) {
                int arrStart=content.indexOf('[',idx);if(arrStart<0)break;int depth=0,arrEnd=-1;
                for(int i=arrStart;i<content.length();i++){char c=content.charAt(i);if(c=='[')depth++;else if(c==']'&&--depth==0){arrEnd=i;break;}}
                if(arrEnd<0)break;
                String notesBlock=content.substring(arrStart+1,arrEnd);
                int secStart=content.lastIndexOf('{',idx);int secEnd=content.indexOf('}',arrEnd);boolean mustHit=true;
                if(secStart>=0&&secEnd>=0){Matcher m=Pattern.compile("\\\"mustHitSection\\\"\\s*:\\s*(true|false)").matcher(content.substring(secStart,secEnd));if(m.find())mustHit=Boolean.parseBoolean(m.group(1));}
                Matcher nm=Pattern.compile("\\[\\s*([0-9.]+)\\s*,\\s*(\\d+)\\s*,\\s*([0-9.]+)").matcher(notesBlock);
                while(nm.find()){long time=(long)Double.parseDouble(nm.group(1));int raw=Integer.parseInt(nm.group(2));long sustain=(long)Double.parseDouble(nm.group(3));
                    if(raw>=0&&raw<=7){boolean opp=raw>=4||!mustHit;int lane=raw%4;loaded.add(new ChartNote(time,lane,sustain,opp));}}
                idx=arrEnd+1;
            }
            
            if(loaded.isEmpty() && loadedEvents.isEmpty()){judgment="JSON sin notas ni eventos";return;}
            
            loaded.sort(Comparator.comparingLong(n->n.timeMs));
            loadedEvents.sort(Comparator.comparingLong(e->e.timeMs));
            chartData=loaded;
            eventData=loadedEvents;
            restartSong();
            judgment="Cargado ("+chartData.size()+" notas, "+eventData.size()+" eventos)";
        }catch(Exception ex){judgment="Error al leer JSON";}
    }

    public class MyKeyAdapter extends KeyAdapter {
        @Override public void keyPressed(KeyEvent e){int lane=mapKeyToLane(e.getKeyCode());if(lane!=-1&&!keyHeld[lane]){keyHeld[lane]=true;checkHit(lane);}}
        @Override public void keyReleased(KeyEvent e){int lane=mapKeyToLane(e.getKeyCode());if(lane!=-1)keyHeld[lane]=false;}
        
        private int mapKeyToLane(int code){
            switch(code){
                case KeyEvent.VK_LEFT:  case KeyEvent.VK_D: return 0;
                case KeyEvent.VK_DOWN:  case KeyEvent.VK_F: return 1;
                case KeyEvent.VK_UP:    case KeyEvent.VK_J: return 2;
                case KeyEvent.VK_RIGHT: case KeyEvent.VK_K: return 3;
                case KeyEvent.VK_Z: return 0;
                case KeyEvent.VK_X: return 1;
                case KeyEvent.VK_QUOTE: return 2; 
                case KeyEvent.VK_PERIOD: return 3; 
                default: return -1;
            }
        }
    }
}