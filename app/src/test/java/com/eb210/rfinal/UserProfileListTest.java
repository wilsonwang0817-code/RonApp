package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UserProfileListTest {

    @Test
    public void firstUserReusesLegacyData() {
        UserProfileList list = new UserProfileList();
        UserProfileList.Profile p = list.ensureLegacyUser(1000);
        assertEquals("", p.suffix);           // 沿用舊檔名，舊紀錄不用搬
        assertEquals("使用者 1", p.name);
        assertEquals(p.id, list.current().id);
        // 再呼叫一次不會多建
        list.ensureLegacyUser(2000);
        assertEquals(1, list.size());
    }

    @Test
    public void newUsersGetOwnSuffix() {
        UserProfileList list = new UserProfileList();
        list.ensureLegacyUser(0);
        UserProfileList.Profile a = list.add("小明", 1);
        UserProfileList.Profile b = list.add("小華", 2);
        assertTrue(a.suffix.startsWith("_"));
        assertNotEquals(a.suffix, b.suffix);
        assertEquals(9, a.suffix.length());
        // 新增不會自動切換
        assertEquals("使用者 1", list.current().name);
    }

    @Test
    public void emptyNameGetsDefault() {
        UserProfileList list = new UserProfileList();
        list.ensureLegacyUser(0);
        assertEquals("使用者 2", list.add("   ", 1).name);
        assertEquals("使用者 3", list.add(null, 2).name);
    }

    @Test
    public void namesAreCleaned() {
        assertEquals("小明", UserProfileList.cleanName("  小明\n "));
        assertEquals("a b", UserProfileList.cleanName("a\tb"));
        assertEquals(UserProfileList.MAX_NAME_LENGTH, UserProfileList.cleanName("一二三四五六七八九十一二三四").length());
    }

    @Test
    public void cannotRemoveLastUser() {
        UserProfileList list = new UserProfileList();
        UserProfileList.Profile only = list.ensureLegacyUser(0);
        assertNull(list.remove(only.id));
        assertEquals(1, list.size());
    }

    @Test
    public void removingCurrentFallsBackToFirst() {
        UserProfileList list = new UserProfileList();
        UserProfileList.Profile first = list.ensureLegacyUser(0);
        UserProfileList.Profile second = list.add("小明", 1);
        assertTrue(list.setCurrent(second.id));
        assertEquals(second.id, list.remove(second.id).id);
        assertEquals(first.id, list.current().id);
    }

    @Test
    public void renameAndSetCurrentValidate() {
        UserProfileList list = new UserProfileList();
        UserProfileList.Profile p = list.ensureLegacyUser(0);
        assertTrue(list.rename(p.id, "阿嬤"));
        assertEquals("阿嬤", list.current().name);
        assertFalse(list.rename(p.id, "  "));
        assertFalse(list.setCurrent("no-such-id"));
    }

    @Test
    public void serializeRoundTrip() {
        UserProfileList list = new UserProfileList();
        list.ensureLegacyUser(10);
        UserProfileList.Profile b = list.add("名字|含特殊字", 20);
        list.setCurrent(b.id);
        UserProfileList back = UserProfileList.parse(list.serialize());
        assertEquals(2, back.size());
        assertEquals(b.id, back.current().id);
        assertEquals("名字|含特殊字", back.current().name);
        assertEquals(b.suffix, back.current().suffix);
        assertEquals("", back.all().get(0).suffix);
        assertEquals(serializeOf(list), serializeOf(back));
    }

    @Test
    public void badDataGivesEmptyList() {
        assertEquals(0, UserProfileList.parse(null).size());
        assertEquals(0, UserProfileList.parse("").size());
        UserProfileList partial = UserProfileList.parse("abc\nbroken line\nid1\t\tnotanumber\tX");
        assertEquals(0, partial.size());
        assertNull(partial.current());
    }

    private static String serializeOf(UserProfileList l) {
        return l.serialize();
    }
}
