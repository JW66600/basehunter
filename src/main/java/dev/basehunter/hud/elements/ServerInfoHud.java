package dev.basehunter.hud.elements;

public class ServerInfoHud extends TextElement {
    public ServerInfoHud() { super("server-info", "Server address, player count and brand.", 1, 0.86, false); }
    @Override protected String label() { return "Server"; }
    @Override protected String value() {
        String ip = mc.isLocalServer() ? "Singleplayer" : mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "?";
        int players = mc.getConnection() == null ? 0 : mc.getConnection().getOnlinePlayers().size();
        String brand = mc.getConnection() == null ? null : mc.getConnection().serverBrand();
        return ip + " §8| §f" + players + " §7online" + (brand != null ? " §8| §7" + brand : "");
    }
}
