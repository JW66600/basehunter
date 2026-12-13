package dev.basehunter.module;

public enum Category {
    BaseHunting("Base Hunting"),
    Combat("Combat"),
    Movement("Movement"),
    Player("Player"),
    Render("Visuals"),
    World("World"),
    Hud("HUD"),
    Misc("Misc");

    public final String title;

    Category(String title) { this.title = title; }
}
