package com.krovex.launcher.ui.screens;

import com.krovex.launcher.auth.AccountManager;
import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.theme.KrovexTheme;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GridBagLayout;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;

public final class SignInDialog
extends JDialog {
    public SignInDialog(Frame owner, KrovexTheme theme, final AccountManager accountManager, final Consumer<MicrosoftAccount> onSignedIn) {
        super(owner, "Add Account", true);
        this.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setUndecorated(true);
        CreateInstanceDialog.glassRoot(this, 24);
        this.setLayout(new BorderLayout());
        getRootPane().registerKeyboardAction(event -> dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        com.krovex.launcher.ui.MockupChrome.dimOwner(this);
        this.setSize(500, 380);
        this.setLocationRelativeTo(owner);
        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, 1));
        content.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        JPanel heading = new JPanel(new BorderLayout(14, 0));
        heading.setOpaque(false);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        heading.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        JLabel title = new JLabel("Add account");
        title.setFont(Deck.sans(500, 22, -.02f));
        title.setForeground(java.awt.Color.WHITE);
        title.setIcon(com.krovex.launcher.ui.MockupChrome.icon("brand", 30));
        title.setIconTextGap(14);
        heading.add(title, BorderLayout.CENTER);
        JPanel closeHolder = new JPanel(new GridBagLayout());
        closeHolder.setOpaque(false);
        closeHolder.add(CreateInstanceDialog.closeButton(this::dispose, "Close"));
        heading.add(closeHolder, BorderLayout.EAST);
        content.add(heading);
        content.add(Box.createVerticalStrut(12));
        JTextArea intro = CreateInstanceDialog.wrapText("Sign in with the Microsoft account that owns Minecraft: Java Edition.",
                13, false, Deck.text2());
        intro.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        content.add(intro);
        content.add(Box.createVerticalStrut(18));
        final JTextArea statusLabel = CreateInstanceDialog.wrapText(" ", 13, false, Deck.text2());
        statusLabel.setAlignmentX(0.0f);
        final JButton microsoftButton = new DeckButton("Sign in with Microsoft", Deck.Look.PRIMARY, null).icon("arrowRight").height(44).stretch();
        boolean microsoftAvailable = accountManager.canSignInWithMicrosoft();
        microsoftButton.setEnabled(microsoftAvailable);
        microsoftButton.setAlignmentX(LEFT_ALIGNMENT);
        microsoftButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        microsoftButton.addActionListener(e -> {
            microsoftButton.setEnabled(false);
            statusLabel.setText("Choose your Microsoft account in your browser\u2026");
            new SwingWorker<MicrosoftAccount, Void>(){

                @Override
                protected MicrosoftAccount doInBackground() throws Exception {
                    return SignInDialog.this.accountManagerFieldSignIn(accountManager);
                }

                @Override
                protected void done() {
                    try {
                        MicrosoftAccount account = (MicrosoftAccount)this.get();
                        onSignedIn.accept(account);
                        SignInDialog.this.dispose();
                    }
                    catch (Exception ex) {
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        statusLabel.setText(" ");
                        com.krovex.launcher.ui.DeckAlert.show(getRootPane(), "Microsoft sign-in",
                                cause.getMessage() == null ? "Sign-in did not finish." : cause.getMessage(), true);
                        microsoftButton.setEnabled(true);
                    }
                }
            }.execute();
        });
        JTextArea subtitle = CreateInstanceDialog.wrapText(microsoftAvailable
                ? "Choose your account on Microsoft\u2019s sign-in page."
                : "Microsoft sign-in is unavailable in this build.", 13, false,
                microsoftAvailable ? Deck.text2() : Deck.danger());
        JLabel microsoftHeading = new JLabel("Microsoft account",
                com.krovex.launcher.ui.MockupChrome.icon("microsoft", 26), JLabel.LEFT);
        microsoftHeading.setFont(Deck.sans(500, 16, -.01f));
        microsoftHeading.setForeground(java.awt.Color.WHITE);
        microsoftHeading.setIconTextGap(12);
        microsoftHeading.setAlignmentX(LEFT_ALIGNMENT);
        JPanel card = new DeckCard(null);
        card.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.add(microsoftHeading);
        card.add(Box.createVerticalStrut(6));
        card.add(subtitle);
        card.add(Box.createVerticalStrut(14));
        card.add(microsoftButton);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 170));
        content.add(card);
        content.add(Box.createVerticalStrut(16));
        content.add(statusLabel);
        content.add(Box.createVerticalGlue());
        this.add((Component)content, "Center");
    }

    private MicrosoftAccount accountManagerFieldSignIn(AccountManager accountManager) throws Exception {
        return accountManager.signInNewAccount();
    }
}
