package com.craftserver.moneyrankshop;

import java.io.File;
import java.sql.*;
import java.util.*;

public final class Database implements AutoCloseable {
    private final Connection connection;
    public Database(File file) throws SQLException {
        file.getParentFile().mkdirs();
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement s = connection.createStatement()) {
            s.executeUpdate("PRAGMA journal_mode=WAL");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS active_ranks (uuid TEXT NOT NULL, world TEXT NOT NULL, rank_id TEXT NOT NULL, lp_group TEXT NOT NULL, expires_at INTEGER NOT NULL, purchased_at INTEGER NOT NULL, PRIMARY KEY(uuid, world))");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS purchase_history (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL, player_name TEXT NOT NULL, world TEXT NOT NULL, rank_id TEXT NOT NULL, lp_group TEXT NOT NULL, months INTEGER NOT NULL, price REAL NOT NULL, purchased_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)");
        }
    }
    public synchronized void savePurchase(UUID uuid, String player, String world, String rank, String group, int months, double price, long now, long expiry) throws SQLException {
        connection.setAutoCommit(false);
        try (PreparedStatement a = connection.prepareStatement("INSERT INTO purchase_history(uuid,player_name,world,rank_id,lp_group,months,price,purchased_at,expires_at) VALUES(?,?,?,?,?,?,?,?,?)");
             PreparedStatement b = connection.prepareStatement("INSERT INTO active_ranks(uuid,world,rank_id,lp_group,expires_at,purchased_at) VALUES(?,?,?,?,?,?) ON CONFLICT(uuid,world) DO UPDATE SET rank_id=excluded.rank_id,lp_group=excluded.lp_group,expires_at=excluded.expires_at,purchased_at=excluded.purchased_at")) {
            a.setString(1,uuid.toString()); a.setString(2,player); a.setString(3,world); a.setString(4,rank); a.setString(5,group); a.setInt(6,months); a.setDouble(7,price); a.setLong(8,now); a.setLong(9,expiry); a.executeUpdate();
            b.setString(1,uuid.toString()); b.setString(2,world); b.setString(3,rank); b.setString(4,group); b.setLong(5,expiry); b.setLong(6,now); b.executeUpdate();
            connection.commit();
        } catch (SQLException e) { connection.rollback(); throw e; } finally { connection.setAutoCommit(true); }
    }
    public synchronized ActiveRank getActive(UUID uuid, String world) throws SQLException {
        try (PreparedStatement p=connection.prepareStatement("SELECT rank_id,lp_group,expires_at FROM active_ranks WHERE uuid=? AND world=?")) {
            p.setString(1,uuid.toString()); p.setString(2,world); try(ResultSet r=p.executeQuery()) { return r.next()?new ActiveRank(r.getString(1),r.getString(2),r.getLong(3)):null; }
        }
    }
    public synchronized List<ExpiredRank> expired(long now) throws SQLException {
        List<ExpiredRank> out=new ArrayList<>();
        try(PreparedStatement p=connection.prepareStatement("SELECT uuid,world,rank_id,lp_group FROM active_ranks WHERE expires_at<=?")) { p.setLong(1,now); try(ResultSet r=p.executeQuery()){ while(r.next()) out.add(new ExpiredRank(UUID.fromString(r.getString(1)),r.getString(2),r.getString(3),r.getString(4))); } }
        return out;
    }
    public synchronized void deleteActive(UUID uuid,String world) throws SQLException { try(PreparedStatement p=connection.prepareStatement("DELETE FROM active_ranks WHERE uuid=? AND world=?")){p.setString(1,uuid.toString());p.setString(2,world);p.executeUpdate();} }
    public synchronized List<String> history(UUID uuid,int limit) throws SQLException {
        List<String> out=new ArrayList<>();
        try(PreparedStatement p=connection.prepareStatement("SELECT world,rank_id,months,price,expires_at FROM purchase_history WHERE uuid=? ORDER BY id DESC LIMIT ?")){p.setString(1,uuid.toString());p.setInt(2,limit);try(ResultSet r=p.executeQuery()){while(r.next())out.add("world="+r.getString(1)+", rank="+r.getString(2)+", months="+r.getInt(3)+", price="+r.getDouble(4)+", expires="+r.getLong(5));}}
        return out;
    }
    @Override public synchronized void close() throws SQLException { connection.close(); }
    public record ActiveRank(String rankId,String group,long expiresAt){}
    public record ExpiredRank(UUID uuid,String world,String rankId,String group){}
}
