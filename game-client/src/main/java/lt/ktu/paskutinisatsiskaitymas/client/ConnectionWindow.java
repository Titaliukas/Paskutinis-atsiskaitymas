package lt.ktu.paskutinisatsiskaitymas.client;

import com.studiohartman.jamepad.ControllerManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLayeredPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleResult;
import lt.ktu.paskutinisatsiskaitymas.protocol.Welcome;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.ErrorMessage;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;

/** EDT-only window: top bar, one screen per connection phase, and a settings layer on the glass pane. */
final class ConnectionWindow extends JFrame {
    private final CharacterSelectionPanel characterPicker = new CharacterSelectionPanel();
    private final GameClientFacade facade = new GameClientFacade();
    private final PixelButton undoSelection = new PixelButton("Undo change", PixelButton.Variant.SECONDARY);
    private final PixelButton confirm = new PixelButton("Confirm character", PixelButton.Variant.ACCENT);
    private final PixelButton disconnect = new PixelButton("Disconnect", PixelButton.Variant.SECONDARY);
    private final PixelButton settingsButton = new PixelButton("Settings", PixelButton.Variant.SECONDARY);
    private final JLabel status = new JLabel("Disconnected");
    private final RoomHeader roomHeader = new RoomHeader(status::setText);
    private final BrandMark brand = new BrandMark();
    private final RoomBrowserPanel rooms;
    private final LobbyPanel lobbyPanel = new LobbyPanel(facade::startGame);
    private final ConnectionScreen connectionScreen;
    private final SettingsOverlay settings;
    private UUID localPlayerId;
    private LobbyState lobby;
    private MatchSnapshot match;
    private long controlRound = -1;
    private final PostMatchStatsPanel statsPanel = new PostMatchStatsPanel(
            ready -> facade.setRematchReady(match.round(), ready), () -> facade.playAgain(match.round()));
    private ConnectionStatus.State phase = ConnectionStatus.State.DISCONNECTED;
    private boolean busy;
    private final GamePanel gamePanel = new GamePanel(ParticleStatsSink.consoleAndCsv());
    private final TrainingConsolePanel trainingConsole = new TrainingConsolePanel(facade::sendConsoleCommand,
            this::closeTrainingConsole);
    private final PixelButton consoleButton = new PixelButton("/ Console", PixelButton.Variant.SECONDARY);
    private final CardLayout screenLayout = new CardLayout();
    private final JPanel screens = new JPanel(screenLayout);
    private final GlowBackdrop backdrop = new GlowBackdrop(new BorderLayout(8, 12));
    private final GameWindowSizing gameWindowSizing = new GameWindowSizing();
    /** Shared SDL controller access, or null when the native library could not be loaded. */
    private final ControllerManager controllers = createControllerManager();
    private InputSource input;
    private InputDevice currentDevice = InputDevice.KEYBOARD;
    private boolean fullscreen;
    private Rectangle windowedBounds;

    ConnectionWindow(String initialAddress, String initialNickname) {
        super("Paskutinis atsiskaitymas");
        setIconImage(AssetManager.getInstance().getImage("PATASIJUS_PORTRAIT"));
        facade.addObserver(new ClientEvents() {
            @Override
            public void onConnectionStatus(ConnectionStatus update) {
                showStatus(update);
            }

            @Override
            public void onJoined(Welcome welcome) {
                localPlayerId = welcome.playerId();
                updateUndoSelection();
                gamePanel.setLocalPlayerId(welcome.playerId());
                gamePanel.requestFocusInWindow();
            }

            @Override
            public void onLobbyState(LobbyState state) {
                roomHeader.showRoom(state, localPlayerId);
                lobby = state;
                if (statsPanel.isVisible()) {
                    statsPanel.showReadiness(state, localPlayerId);
                } else if (state.phase() == LobbyState.Phase.WAITING) {
                    lobbyPanel.showLobby(state, localPlayerId);
                }
            }

            @Override
            public void onLobbyList(LobbyList page) {
                rooms.showPage(page);
            }

            @Override
            public void onRequestPending(boolean pending) {
                busy = pending;
                updateControls();
            }

            @Override
            public void onRequestError(ErrorMessage error) {
                status.setText(error.message());
                if (phase == ConnectionStatus.State.BROWSING && error.code().startsWith("LOBBY_")) {
                    rooms.resetPages();
                }
            }

            @Override
            public void onSnapshot(WorldSnapshot snapshot) {
                showSnapshot(snapshot);
            }

            @Override
            public void onConsoleResult(ConsoleResult result) {
                trainingConsole.showResult(result);
            }
        });
        input = InputDevice.KEYBOARD.create(gamePanel, controllers);
        input.setListener(this::sendGameplayInput);
        List<InputDevice> devices = new ArrayList<>();
        for (InputDevice device : InputDevice.values()) {
            if (!device.gamepad() || controllers != null) {
                devices.add(device);
            }
        }
        settings = new SettingsOverlay(initialNickname, devices, () -> closeSettings(true),
                () -> closeSettings(false), this::leaveFromSettings);
        // A layered-pane layer (not the glass pane) keeps combo popups above the overlay and clickable.
        getLayeredPane().add(settings, JLayeredPane.MODAL_LAYER);
        getLayeredPane().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                settings.setBounds(0, 0, getLayeredPane().getWidth(), getLayeredPane().getHeight());
            }
        });
        facade.addObserver(new NotificationObserver(gamePanel));
        connectionScreen = new ConnectionScreen(initialAddress, this::connectToServer);
        rooms = new RoomBrowserPanel(
                arena -> roomAction(() -> facade.createLobby(settings.nickname(), arena)),
                code -> roomAction(() -> facade.joinLobby(settings.nickname(), code)), facade::requestLobbyPage);

        JPanel topBar = new JPanel(new BorderLayout(8, 0));
        topBar.setOpaque(false);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        consoleButton.setVisible(false);
        consoleButton.addActionListener(event -> openTrainingConsole());
        buttons.add(consoleButton);
        buttons.add(disconnect);
        buttons.add(settingsButton);
        topBar.add(brand, BorderLayout.WEST);
        JPanel headerSlot = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        headerSlot.setOpaque(false);
        headerSlot.add(roomHeader);
        topBar.add(headerSlot, BorderLayout.CENTER);
        topBar.add(buttons, BorderLayout.EAST);
        roomHeader.setVisible(false);

        JPanel content = backdrop;
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 12, 16));
        content.add(topBar, BorderLayout.NORTH);

        screens.add(connectionScreen, "connection");
        screens.add(rooms, "rooms");
        JPanel selectionScreen = new JPanel(new BorderLayout());
        selectionScreen.add(characterPicker, BorderLayout.CENTER);
        JPanel selectionActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        selectionActions.add(undoSelection);
        selectionActions.add(confirm);
        selectionScreen.add(selectionActions, BorderLayout.SOUTH);
        screens.add(selectionScreen, "selection");
        gamePanel.setLayout(new BorderLayout());
        gamePanel.add(trainingConsole, BorderLayout.SOUTH);
        gamePanel.getInputMap().put(KeyStroke.getKeyStroke('/'), "openConsole");
        gamePanel.getActionMap().put("openConsole", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                openTrainingConsole();
            }
        });
        screens.add(gamePanel, "game");
        screens.add(statsPanel, "stats");
        screens.add(lobbyPanel, "lobby");
        screens.setOpaque(false);
        content.add(screens, BorderLayout.CENTER);
        status.putClientProperty("html.disable", Boolean.TRUE);
        status.setForeground(KtuTheme.PERIWINKLE);
        status.setFont(KtuTheme.body(24f));
        content.add(status, BorderLayout.SOUTH);
        setContentPane(content);
        installWindowShortcuts();
        updateControls();
        characterPicker.setSelectedCharacter(facade.selectedCharacter());
        undoSelection.setEnabled(false);
        characterPicker.setSelectionListener(selected -> {
            facade.selectCharacter(selected);
            characterPicker.setStats(facade.stats());
            updateUndoSelection();
        });
        characterPicker.setStatChangeListener((stat, value) -> {
            facade.changeStat(stat, value);
            characterPicker.setStats(facade.stats());
            updateUndoSelection();
        });
        undoSelection.addActionListener(event -> {
            facade.undoSelection();
            characterPicker.setSelectedCharacter(facade.selectedCharacter());
            characterPicker.setStats(facade.stats());
            updateUndoSelection();
        });
        confirm.addActionListener(event -> roomAction(facade::confirmCharacter));
        disconnect.addActionListener(event -> facade.disconnect());
        settingsButton.setToolTipText("Esc");
        settingsButton.addActionListener(event -> openSettings());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                input.close();
                if (controllers != null) {
                    controllers.quitSDLGamepad();
                }
                clearGame();
                facade.close();
            }
        });
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        pack();
        setMinimumSize(new Dimension(720, 500));
        setLocationByPlatform(true);
    }

    /** Esc opens or closes settings (or the training console); F11 toggles fullscreen. */
    private void installWindowShortcuts() {
        var inputMap = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        var actionMap = getRootPane().getActionMap();
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "toggleSettings");
        actionMap.put("toggleSettings", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (settings.isOpen()) {
                    closeSettings(false);
                } else if (trainingConsole.isVisible()) {
                    closeTrainingConsole();
                } else {
                    openSettings();
                }
            }
        });
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F11, 0), "toggleFullscreen");
        actionMap.put("toggleFullscreen", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                setFullscreen(!fullscreen);
            }
        });
    }

    private void connectToServer() {
        roomAction(() -> facade.connect(URI.create(connectionScreen.address().trim()), rooms.pageRequest(null)));
    }

    private void roomAction(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException exception) {
            status.setText(exception.getMessage());
        }
    }

    private void showStatus(ConnectionStatus update) {
        phase = update.state();
        if (phase != ConnectionStatus.State.BROWSING) {
            rooms.stopReveal();
        }
        switch (phase) {
            case BROWSING -> {
                localPlayerId = null;
                input.reset();
                clearGame();
                rooms.resetPages();
                screenLayout.show(screens, "rooms");
            }
            case SELECTING -> screenLayout.show(screens, "selection");
            case LOBBY -> screenLayout.show(screens, "lobby");
            case CONNECTED -> {
                screenLayout.show(screens, "game");
                roomHeader.setVisible(false);
                if (!fullscreen && gameWindowSizing.onStatus(phase)) {
                    sizeForGame();
                }
                if (!settings.isOpen()) {
                    gamePanel.requestFocusInWindow();
                }
            }
            case DISCONNECTED, ERROR, CONNECTING -> {
                localPlayerId = null;
                input.reset();
                clearGame();
                screenLayout.show(screens, "connection");
            }
        }
        status.setText(update.detail());
        updateControls();
    }

    private void updateControls() {
        boolean offline = phase == ConnectionStatus.State.DISCONNECTED || phase == ConnectionStatus.State.ERROR;
        boolean choosing = phase == ConnectionStatus.State.SELECTING;
        connectionScreen.setOffline(offline);
        settings.setNicknameEditable(canEditNickname());
        disconnect.setVisible(phase == ConnectionStatus.State.CONNECTING || phase == ConnectionStatus.State.BROWSING);
        consoleButton.setEnabled(!busy);
        roomHeader.setVisible(choosing || phase == ConnectionStatus.State.LOBBY);
        brand.setVisible(!roomHeader.isVisible());
        backdrop.setGlow(phase == ConnectionStatus.State.BROWSING);
        rooms.setBusy(busy);
        lobbyPanel.setBusy(busy);
        statsPanel.setBusy(busy);
        characterPicker.setEnabled(choosing && !busy);
        confirm.setEnabled(choosing && !busy);
        updateUndoSelection();
    }

    private boolean canEditNickname() {
        boolean offline = phase == ConnectionStatus.State.DISCONNECTED || phase == ConnectionStatus.State.ERROR;
        return offline || phase == ConnectionStatus.State.BROWSING && !busy;
    }

    private boolean inRoom() {
        return phase == ConnectionStatus.State.SELECTING || phase == ConnectionStatus.State.LOBBY
                || phase == ConnectionStatus.State.CONNECTED;
    }

    private void openSettings() {
        if (settings.isOpen()) {
            return;
        }
        // Stop the character and release held keys, as the training console does.
        input.reset();
        settings.setBounds(0, 0, getLayeredPane().getWidth(), getLayeredPane().getHeight());
        settings.open(fullscreen, currentDevice, canEditNickname(), inRoom(), !busy);
    }

    private void closeSettings(boolean save) {
        if (save) {
            InputDevice selected = settings.selectedDevice();
            if (selected != null && selected != currentDevice) {
                switchInput(selected);
            }
            setFullscreen(settings.fullscreenSelected());
        }
        settings.close();
        restoreFocus();
    }

    private void leaveFromSettings() {
        settings.close();
        facade.leaveLobby();
    }

    private void restoreFocus() {
        if (trainingConsole.isVisible()) {
            trainingConsole.focusCommand();
        } else if (phase == ConnectionStatus.State.CONNECTED && !statsPanel.isVisible()) {
            gamePanel.requestFocusInWindow();
        }
    }

    /** Borderless fullscreen on the current monitor. A visible frame cannot change decoration, so it is re-shown. */
    private void setFullscreen(boolean value) {
        if (value == fullscreen) {
            return;
        }
        Rectangle target;
        if (value) {
            windowedBounds = getBounds();
            target = getGraphicsConfiguration().getBounds();
        } else {
            target = windowedBounds;
        }
        input.reset();
        fullscreen = value;
        dispose();
        setUndecorated(value);
        setBounds(target);
        setVisible(true);
        settings.showFullscreen(value);
        restoreFocus();
    }

    private void sizeForGame() {
        // Validate the visible card first. pack() would still include the form and both cards' preferences.
        validate();
        Dimension overhead = new Dimension(getWidth() - gamePanel.getWidth(),
                getHeight() - gamePanel.getHeight());
        var configuration = getGraphicsConfiguration();
        Rectangle workArea = new Rectangle(configuration.getBounds());
        Insets reserved = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
        workArea.x += reserved.left;
        workArea.y += reserved.top;
        workArea.width -= reserved.left + reserved.right;
        workArea.height -= reserved.top + reserved.bottom;
        Rectangle target = GameWindowSizing.bounds(getBounds(), workArea, overhead);
        // A fixed minimum must not override the proportional fit on a smaller monitor.
        Dimension minimum = getMinimumSize();
        setMinimumSize(new Dimension(Math.min(minimum.width, target.width), Math.min(minimum.height, target.height)));
        setBounds(target);
        validate();
    }

    private void updateUndoSelection() {
        undoSelection.setEnabled(characterPicker.isEnabled() && facade.canUndoSelection());
    }

    private void openTrainingConsole() {
        if (phase != ConnectionStatus.State.CONNECTED || !consoleButton.isVisible() || busy || settings.isOpen()) {
            return;
        }
        if (!trainingConsole.isVisible()) {
            input.reset();
            trainingConsole.setVisible(true);
            gamePanel.setFocusable(false);
            gamePanel.revalidate();
        }
        trainingConsole.focusCommand();
    }

    private void closeTrainingConsole() {
        input.reset();
        trainingConsole.setVisible(false);
        gamePanel.setFocusable(true);
        gamePanel.revalidate();
        gamePanel.requestFocusInWindow();
    }

    private void showSnapshot(WorldSnapshot snapshot) {
        if (!gamePanel.setSnapshot(snapshot)) {
            return;
        }
        MatchSnapshot previousMatch = match;
        match = snapshot.match();
        long nextControlRound = match.outcome() == null
                && snapshot.players().stream().anyMatch(player -> player.playerId().equals(localPlayerId))
                ? match.round() : -1;
        if (nextControlRound != controlRound) {
            controlRound = -1;
            input.reset();
            controlRound = nextControlRound;
        }
        consoleButton.setVisible(ArenaId.TRAINING.id().equals(snapshot.arena().arenaType()));

        if (match.phase() == MatchSnapshot.Phase.POST_MATCH_STATS) {
            if (!statsPanel.isVisible() || previousMatch.round() != match.round()) {
                statsPanel.showResult(match, localPlayerId);
                statsPanel.showReadiness(lobby, localPlayerId);
                screenLayout.show(screens, "stats");
            }
        } else if (statsPanel.isVisible()) {
            screenLayout.show(screens, "game");
            status.setText((controlRound >= 0 ? "Playing in lobby " : "Spectating in lobby ") + lobby.code());
            if (!settings.isOpen()) {
                gamePanel.requestFocusInWindow();
            }
        }
    }

    private void clearGame() {
        lobby = null;
        match = null;
        controlRound = -1;
        trainingConsole.setVisible(false);
        trainingConsole.clear();
        consoleButton.setVisible(false);
        gamePanel.setFocusable(true);
        gamePanel.clearGame();
    }

    private void sendGameplayInput(PlayerInput state) {
        if (controlRound >= 0 && !trainingConsole.isVisible() && !settings.isOpen()) {
            facade.sendInput(state, controlRound);
        }
    }

    /** Swaps the adapter. Everything else keeps talking to InputSource, so nothing else changes. */
    private void switchInput(InputDevice device) {
        input.reset(); // release anything held on the old device so the character does not keep moving
        input.close();
        currentDevice = device;
        input = device.create(gamePanel, controllers);
        input.setListener(this::sendGameplayInput);
        status.putClientProperty("html.disable", Boolean.TRUE);
        status.setText(device.controlsHint());
    }

    /** Loads SDL for controllers; returns null if the native library is unavailable so the keyboard still works. */
    private static ControllerManager createControllerManager() {
        try {
            ControllerManager manager = new ControllerManager();
            manager.initSDLGamepad();
            return manager;
        } catch (RuntimeException | LinkageError exception) {
            System.getLogger(ConnectionWindow.class.getName())
                    .log(System.Logger.Level.WARNING, "Controller support unavailable", exception);
            return null;
        }
    }
}
