package net.ofatech.helixcore.domain.ports;

import net.ofatech.controlcore.domain.model.PlayerId;

/** Draws the one notice a player sees at a time: a level gained, a quest claimed. */
public interface NoticeHud {

    void show(PlayerId player, String title, String body);

    void hide(PlayerId player);
}
