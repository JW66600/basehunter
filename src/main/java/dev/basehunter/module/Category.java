package dev.basehunter.module;

public enum Category {
    BaseHunting("Base Hunting"),
    Render("Render"),
    Movement("Movement"),
    Combat("Combat"),
    Player("Player"),
    Misc("Misc");

    public final String title;

    Category(String title) { this.title = title; }
}
