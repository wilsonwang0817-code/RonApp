package com.eb210.rfinal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 本機使用者清單(純資料、不碰 Android API，方便單元測試)；存取與畫面由 {@link UserProfiles} 負責。
 *
 * 每位使用者的資料放在「原本的檔名 + suffix」：第一位使用者(從舊版升級上來的)suffix 是空字串，
 * 直接沿用舊的設定檔與錯字本資料庫，舊紀錄一筆都不用搬；之後新增的使用者 suffix 是 "_" + id 前 8 碼。
 * id 用 UUID，之後接伺服器同步時可以直接當使用者識別碼。
 */
final class UserProfileList {

    static final class Profile {
        final String id;
        final String name;
        /** 加在設定檔、資料庫、錄音資料夾名稱後面；第一位(舊資料)使用者是空字串。 */
        final String suffix;
        final long createdAt;

        Profile(String id, String name, String suffix, long createdAt) {
            this.id = id;
            this.name = name;
            this.suffix = suffix;
            this.createdAt = createdAt;
        }

        Profile withName(String newName) {
            return new Profile(id, cleanName(newName), suffix, createdAt);
        }
    }

    static final int MAX_NAME_LENGTH = 12;

    private final List<Profile> profiles = new ArrayList<>();
    private String currentId;

    List<Profile> all() {
        return Collections.unmodifiableList(profiles);
    }

    int size() {
        return profiles.size();
    }

    Profile find(String id) {
        for (Profile p : profiles) {
            if (p.id.equals(id)) {
                return p;
            }
        }
        return null;
    }

    /** 目前使用者；清單是空的時回傳 null。currentId 失效(被刪掉)時退回第一位。 */
    Profile current() {
        Profile p = currentId == null ? null : find(currentId);
        if (p == null && !profiles.isEmpty()) {
            p = profiles.get(0);
            currentId = p.id;
        }
        return p;
    }

    boolean setCurrent(String id) {
        if (find(id) == null) {
            return false;
        }
        currentId = id;
        return true;
    }

    /** 第一次啟動(清單是空的)時建立第一位使用者，沿用舊版的資料(suffix 空字串)。 */
    Profile ensureLegacyUser(long now) {
        if (!profiles.isEmpty()) {
            return current();
        }
        Profile p = new Profile(UUID.randomUUID().toString(), "使用者 1", "", now);
        profiles.add(p);
        currentId = p.id;
        return p;
    }

    Profile add(String name, long now) {
        String id = UUID.randomUUID().toString();
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            clean = defaultName();
        }
        Profile p = new Profile(id, clean, "_" + id.substring(0, 8), now);
        profiles.add(p);
        return p;
    }

    boolean rename(String id, String name) {
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            return false;
        }
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id.equals(id)) {
                profiles.set(i, profiles.get(i).withName(clean));
                return true;
            }
        }
        return false;
    }

    /** 刪除使用者；最後一位不能刪(App 至少要有一位使用者)。 */
    Profile remove(String id) {
        if (profiles.size() <= 1) {
            return null;
        }
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id.equals(id)) {
                Profile removed = profiles.remove(i);
                if (id.equals(currentId)) {
                    currentId = profiles.get(0).id;
                }
                return removed;
            }
        }
        return null;
    }

    /** 「使用者 N」，N 取還沒被用過的最小號碼。 */
    String defaultName() {
        for (int n = 1; ; n++) {
            String candidate = "使用者 " + n;
            boolean used = false;
            for (Profile p : profiles) {
                if (p.name.equals(candidate)) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                return candidate;
            }
        }
    }

    /** 名字去掉換行與分隔用的字元、頭尾空白，最多 MAX_NAME_LENGTH 個字。 */
    static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String s = name.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim();
        return s.length() > MAX_NAME_LENGTH ? s.substring(0, MAX_NAME_LENGTH) : s;
    }

    // ---- 存取：第一行是目前使用者 id，之後每行一位：id \t suffix \t 建立時間 \t 名字 ----

    String serialize() {
        StringBuilder sb = new StringBuilder();
        sb.append(currentId == null ? "" : currentId);
        for (Profile p : profiles) {
            sb.append('\n').append(p.id).append('\t').append(p.suffix).append('\t')
                    .append(p.createdAt).append('\t').append(p.name);
        }
        return sb.toString();
    }

    /** 格式不對的行略過；完全讀不出來時回傳空清單(之後 ensureLegacyUser 會重建第一位)。 */
    static UserProfileList parse(String s) {
        UserProfileList list = new UserProfileList();
        if (s == null || s.isEmpty()) {
            return list;
        }
        String[] lines = s.split("\n", -1);
        for (int i = 1; i < lines.length; i++) {
            String[] f = lines[i].split("\t", 4);
            if (f.length != 4 || f[0].isEmpty()) {
                continue;
            }
            try {
                list.profiles.add(new Profile(f[0], f[3], f[1], Long.parseLong(f[2])));
            } catch (NumberFormatException ignored) {
                // 略過壞掉的那一行
            }
        }
        list.currentId = lines[0].isEmpty() ? null : lines[0];
        return list;
    }
}
