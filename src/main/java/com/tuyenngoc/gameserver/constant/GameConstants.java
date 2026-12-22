package com.tuyenngoc.gameserver.constant;

public class GameConstants {

    public static final String RESOURCE_BASE_URL = "src/main/resources";
    public static final String CONFIG_BASE_URL = RESOURCE_BASE_URL + "/config";
    public static final String DATA_BASE_URL = RESOURCE_BASE_URL + "/data";
    public static final String IMAGE_BASE_URL = RESOURCE_BASE_URL + "/images";
    public static final String BIG_IMAGE_PATH = IMAGE_BASE_URL + "/big-images/bigImage%d.png";
    public static final String BULLET_IMAGE_PATH = IMAGE_BASE_URL + "/bullets/bullet%d.png";
    public static final String EFFECT_PATH = IMAGE_BASE_URL + "/effects/holes";
    public static final String CLAN_ICON_PATH = IMAGE_BASE_URL + "/icons/clans/%d.png";
    public static final String ITEM_ICON_PATH = IMAGE_BASE_URL + "/icons/items/%d.png";
    public static final String MAP_ICON_PATH = IMAGE_BASE_URL + "/maps/bricks/%d.png";
    public static final String MAP_PATH = DATA_BASE_URL + "/maps";
    public static final String MAP_LOGO_PATH = IMAGE_BASE_URL + "/maps/thumbnails";
    public static final String PLAYER_PATH = IMAGE_BASE_URL + "/players";
    public static final String ITEM_SPECIAL_PATH = IMAGE_BASE_URL + "/icons/special-items.png";

    public static final String CACHE_FOLDER = "cache";
    public static final String MAP_CACHE_NAME = CACHE_FOLDER + "/valuesdata2";
    public static final String PLAYER_CACHE_NAME = CACHE_FOLDER + "/playerdata2";
    public static final String EQUIP_CACHE_NAME = CACHE_FOLDER + "/equipdata2";
    public static final String LEVEL_CACHE_NAME = CACHE_FOLDER + "/levelCData2";
    public static final String ICON_CACHE_NAME = CACHE_FOLDER + "/icondata2";

    public static final byte MAX_EQUIPMENT_SLOTS = 100;
    public static final byte MAX_SPECIAL_ITEM_SLOTS = 100;
    public static final byte MAX_FIGHT_ITEM_QUANTITY = 99;
    public static final byte MAX_FRIENDS = 100;
    public static final short MAX_ABILITY_VALUE = 32_000;
    public static final short MAX_QUANTITY = 30_000;
    public static final byte POINT_ON_LEVEL = 3;

    private static final int MAX_INT_VALUE = 2_000_000_000;
    public static final int MAX_XU = MAX_INT_VALUE;
    public static final int MIN_XU = -MAX_INT_VALUE;
    public static final int MAX_LUONG = MAX_INT_VALUE;
    public static final int MIN_LUONG = -MAX_INT_VALUE;
    public static final int MAX_CUP = MAX_INT_VALUE;
    public static final int MIN_CUP = -MAX_INT_VALUE;
    public static final int MAX_XP = MAX_INT_VALUE;
    public static final int MIN_XP = -MAX_INT_VALUE;

    public static final int[] TOP_BONUS = {30000, 20000, 10000};
}
