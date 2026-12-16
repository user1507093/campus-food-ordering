package com.campus.order.config;

import java.time.LocalDate;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import com.campus.order.entity.Account;
import com.campus.order.entity.Address;
import com.campus.order.entity.Category;
import com.campus.order.entity.Coupon;
import com.campus.order.entity.Dish;
import com.campus.order.entity.OrderEntity;
import com.campus.order.entity.User;
import com.campus.order.repository.AccountRepository;
import com.campus.order.repository.AddressRepository;
import com.campus.order.repository.CategoryRepository;
import com.campus.order.repository.CouponRepository;
import com.campus.order.repository.DishRepository;
import com.campus.order.repository.OrderRepository;
import com.campus.order.repository.UserRepository;
import com.campus.order.security.PasswordUtil;

/**
 * 首次启动时写入示例菜品、演示账号、账户、地址簿与优惠券
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final DishRepository dishRepository;
    private final AccountRepository accountRepository;
    private final CouponRepository couponRepository;
    private final UserRepository userRepository;
    private final AddressRepository addressRepository;
    private final OrderRepository orderRepository;
    private final CategoryRepository categoryRepository;

    public DataSeeder(DishRepository dishRepository,
                      AccountRepository accountRepository,
                      CouponRepository couponRepository,
                      UserRepository userRepository,
                      AddressRepository addressRepository,
                      OrderRepository orderRepository,
                      CategoryRepository categoryRepository) {
        this.dishRepository = dishRepository;
        this.accountRepository = accountRepository;
        this.couponRepository = couponRepository;
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
        this.orderRepository = orderRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    public void run(String... args) {
        if (categoryRepository.count() == 0) {
            categoryRepository.save(category("rice", "米饭", 1));
            categoryRepository.save(category("noodle", "面食", 2));
            categoryRepository.save(category("side", "小菜", 3));
        }
        // 饮品分类：已有数据库也能自动补齐
        ensureCategory("drink", "饮品", 4);

        if (dishRepository.count() == 0) {
            dishRepository.save(dish("鱼香茄子饭", "鱼香茄子 · 清蒸米饭", 12, "rice", "正餐", "/dishes/yuxiang.jpg"));
            dishRepository.save(dish("番茄鸡蛋面", "鲜番茄 · 鸡蛋 · 手工面", 10, "noodle", "菜谱-1", "/dishes/fanqie.jpg"));
            dishRepository.save(dish("照烧鸡腿饭", "照烧鸡腿 · 西兰花 · 米饭", 16, "rice", "菜谱-2", "/dishes/jitui.jpg"));
            dishRepository.save(dish("蒜蓉小青菜", "时令青菜 · 新鲜蒜蓉", 5, "side", "零食", "/dishes/qingcai.jpg"));
        }

        // 扩充菜单：按菜名幂等补齐（已存在或被商家删除的菜不会重复添加）
        ensureDish("宫保鸡丁饭", "鸡丁 · 花生 · 时蔬", 13, "rice", "正餐", "/dishes/gongbao.jpg");
        ensureDish("红烧肉饭", "五花肉 · 卤蛋 · 米饭", 16, "rice", "正餐", "/dishes/hongshaorou.jpg");
        ensureDish("咖喱牛肉饭", "咖喱牛肉 · 土豆 · 胡萝卜", 17, "rice", "正餐", "/dishes/gali.jpg");
        ensureDish("青椒肉丝饭", "青椒 · 肉丝 · 米饭", 12, "rice", "正餐", "/dishes/qingjiao.jpg");
        ensureDish("番茄牛腩饭", "牛腩 · 番茄 · 米饭", 18, "rice", "正餐", "/dishes/fanqieniu.jpg");
        ensureDish("梅菜扣肉饭", "梅干菜 · 五花肉 · 米饭", 15, "rice", "正餐", "/dishes/meicai.jpg");
        ensureDish("香菇滑鸡饭", "香菇 · 鸡腿肉 · 米饭", 14, "rice", "正餐", "/dishes/xianggu.jpg");
        ensureDish("黑椒牛柳饭", "黑椒牛柳 · 洋葱 · 米饭", 17, "rice", "正餐", "/dishes/heijiao.jpg");
        ensureDish("扬州炒饭", "虾仁 · 火腿 · 鸡蛋", 11, "rice", "正餐", "/dishes/yangzhou.jpg");
        ensureDish("蛋炒饭", "鸡蛋 · 青豆 · 米饭", 9, "rice", "正餐", "/dishes/danchaofan.jpg");
        ensureDish("卤肉饭", "卤肉 · 卤蛋 · 米饭", 13, "rice", "正餐", "/dishes/lurou.jpg");
        ensureDish("土豆烧肉饭", "土豆 · 红烧肉 · 米饭", 13, "rice", "正餐", "/dishes/tudou.jpg");
        ensureDish("红烧牛肉面", "牛腩 · 手工面 · 青菜", 15, "noodle", "菜谱-1", "/dishes/niuroumian.jpg");
        ensureDish("重庆小面", "麻辣汤底 · 花生碎 · 面条", 11, "noodle", "菜谱-1", "/dishes/xiaomian.jpg");
        ensureDish("炸酱面", "肉酱 · 黄瓜丝 · 面条", 12, "noodle", "菜谱-1", "/dishes/zhajiang.jpg");
        ensureDish("酸辣粉", "红薯粉 · 酸辣汤 · 花生", 10, "noodle", "菜谱-1", "/dishes/suanlafen.jpg");
        ensureDish("鸡丝凉面", "鸡丝 · 黄瓜 · 芝麻酱", 11, "noodle", "菜谱-1", "/dishes/jisiliangmian.jpg");
        ensureDish("三鲜馄饨", "鲜肉 · 虾仁 · 紫菜", 10, "noodle", "菜谱-1", "/dishes/huntun.jpg");
        ensureDish("牛肉拌面", "牛肉片 · 香葱 · 面条", 14, "noodle", "菜谱-1", "/dishes/niuroubanmian.jpg");
        ensureDish("阳春面", "清汤 · 葱花 · 细面", 8, "noodle", "菜谱-1", "/dishes/yangchunmian.jpg");
        ensureDish("凉拌黄瓜", "黄瓜 · 蒜末 · 香醋", 5, "side", "零食", "/dishes/lianghuanggua.jpg");
        ensureDish("手撕包菜", "包菜 · 干辣椒 · 蒜香", 6, "side", "零食", "/dishes/shousibaocai.jpg");
        ensureDish("麻婆豆腐", "嫩豆腐 · 肉末 · 麻辣", 7, "side", "零食", "/dishes/mapo.jpg");
        ensureDish("可乐鸡翅", "鸡翅 · 可乐汁 · 芝麻", 8, "side", "零食", "/dishes/kelejichi.jpg");
        ensureDish("酸辣土豆丝", "土豆丝 · 青椒 · 香醋", 5, "side", "零食", "/dishes/tudousi.jpg");

        // 饮品：奶茶、果茶、咖啡、豆浆等
        ensureDish("珍珠奶茶", "红茶 · 鲜奶 · 珍珠", 9, "drink", "饮品", "/dishes/zhenzhunaicha.jpg");
        ensureDish("杨枝甘露", "芒果 · 西柚 · 椰奶", 12, "drink", "饮品", "/dishes/yangzhiganlu.jpg");
        ensureDish("柠檬茶", "柠檬 · 绿茶 · 冰块", 8, "drink", "饮品", "/dishes/ningmengcha.jpg");
        ensureDish("美式咖啡", "深烘咖啡豆 · 冰/热可选", 10, "drink", "饮品", "/dishes/meishikafei.jpg");
        ensureDish("拿铁", "浓缩咖啡 · 鲜奶", 12, "drink", "饮品", "/dishes/natie.jpg");
        ensureDish("现磨豆浆", "黄豆 · 现磨 · 微甜", 4, "drink", "饮品", "/dishes/doujiang.jpg");
        ensureDish("酸梅汤", "乌梅 · 山楂 · 冰糖", 5, "drink", "饮品", "/dishes/suanmeitang.jpg");
        ensureDish("芋泥波波奶茶", "芋泥 · 黑糖波波 · 鲜奶", 11, "drink", "饮品", "/dishes/yunibobo.jpg");

        // 兼容旧数据：库存、上下架、销量
        var dishes = dishRepository.findAll();
        boolean dirty = false;
        for (var dish : dishes) {
            if (dish.getStock() == null) {
                dish.setStock(20);
                dirty = true;
            }
            if (dish.getActive() == null) {
                dish.setActive(true);
                dirty = true;
            }
            if (dish.getSales() == null) {
                dish.setSales(0);
                dirty = true;
            }
            if (dish.getSpecs() == null || dish.getSpecs().isBlank()) {
                dish.setSpecs(specsFor(dish.getName()));
                dirty = true;
            }
            if (dish.getLimitPerOrder() == null) {
                dish.setLimitPerOrder(5);
                dirty = true;
            }
            if (dish.getDeleted() == null) {
                dish.setDeleted(false);
                dirty = true;
            }
        }
        if (dirty) {
            dishRepository.saveAll(dishes);
        }

        // 演示账号
        User demo = ensureUser("demo", "123456", "同学", "20260001", "CUSTOMER");
        ensureUser("admin", "admin123", "食堂管理员", null, "ADMIN");

        // 演示账户（历史账户归属 demo）
        Account account = accountRepository.findFirstByOrderByIdAsc().orElse(null);
        if (account == null) {
            account = new Account();
            account.setId(1L);
            account.setUserId(demo.getId());
            account.setBalance(100);
            account.setCampusCard(200);
            account.setPoints(0);
            accountRepository.save(account);
        } else if (account.getUserId() == null) {
            account.setUserId(demo.getId());
            accountRepository.save(account);
        }

        // 历史订单归属 demo
        var orders = orderRepository.findAll();
        boolean orderDirty = false;
        for (OrderEntity order : orders) {
            if (order.getUserId() == null) {
                order.setUserId(demo.getId());
                orderDirty = true;
            }
        }
        if (orderDirty) {
            orderRepository.saveAll(orders);
        }

        // 演示地址簿
        if (addressRepository.count() == 0) {
            addressRepository.save(address(demo.getId(), "同学", "13800000000", "一号宿舍楼下", true));
            addressRepository.save(address(demo.getId(), "同学", "13800000000", "图书馆门口", false));
        }

        // 优惠券：满 20 减 3（90 天有效）、满 30 减 5（5 天后到期，用于展示临期提醒）
        if (couponRepository.count() == 0) {
            couponRepository.save(coupon("NEW3", "满 20 减 3", 20, 3, LocalDate.now().plusDays(90)));
            couponRepository.save(coupon("FULL5", "满 30 减 5", 30, 5, LocalDate.now().plusDays(5)));
        } else {
            // 历史券回填有效期
            for (Coupon item : couponRepository.findAll()) {
                if (item.getExpireAt() == null) {
                    item.setExpireAt("FULL5".equals(item.getCode())
                            ? LocalDate.now().plusDays(5)
                            : LocalDate.now().plusDays(90));
                    couponRepository.save(item);
                }
            }
        }
    }

    private User ensureUser(String username, String password, String nickname, String studentNo, String role) {
        return userRepository.findByUsername(username).orElseGet(() -> {
            User user = new User();
            user.setUsername(username);
            user.setPasswordHash(PasswordUtil.hash(password));
            user.setNickname(nickname);
            user.setStudentNo(studentNo);
            user.setRole(role);
            return userRepository.save(user);
        });
    }

    private Address address(Long userId, String contactName, String phone, String detail, boolean isDefault) {
        Address address = new Address();
        address.setUserId(userId);
        address.setContactName(contactName);
        address.setPhone(phone);
        address.setDetail(detail);
        address.setIsDefault(isDefault);
        return address;
    }

    private Coupon coupon(String code, String title, int threshold, int amount, LocalDate expireAt) {
        Coupon coupon = new Coupon();
        coupon.setCode(code);
        coupon.setTitle(title);
        coupon.setThreshold(threshold);
        coupon.setAmount(amount);
        coupon.setEnabled(true);
        coupon.setExpireAt(expireAt);
        return coupon;
    }

    private Category category(String key, String label, int sortOrder) {
        Category category = new Category();
        category.setCategoryKey(key);
        category.setLabel(label);
        category.setSortOrder(sortOrder);
        category.setActive(true);
        return category;
    }

    /** 分类幂等补齐：已存在时跳过 */
    private void ensureCategory(String key, String label, int sortOrder) {
        if (categoryRepository.findByCategoryKey(key).isPresent()) {
            return;
        }
        categoryRepository.save(category(key, label, sortOrder));
    }

    /** 菜单扩充：同名菜品已存在时跳过，避免重复插入 */
    private void ensureDish(String name, String desc, int price, String category, String image, String photo) {
        if (dishRepository.findFirstByName(name).isPresent()) {
            return;
        }
        dishRepository.save(dish(name, desc, price, category, image, photo));
    }

    private Dish dish(String name, String desc, int price, String category, String image, String photo) {        Dish dish = new Dish();
        dish.setName(name);
        dish.setDescription(desc);
        dish.setPrice(price);
        dish.setCategory(category);
        dish.setImage(image);
        dish.setPhoto(photo);
        dish.setStock(20);
        dish.setActive(true);
        dish.setSales(0);
        dish.setSpecs(specsFor(name));
        dish.setLimitPerOrder(5);
        dish.setDeleted(false);
        return dish;
    }

    /** 按菜品配置规格：份量、辣度、加料；饮品使用杯型和加料 */
    private String specsFor(String name) {
        if (name.contains("奶茶") || name.contains("甘露") || name.contains("柠檬茶")
                || name.contains("咖啡") || name.contains("拿铁")
                || name.contains("豆浆") || name.contains("酸梅汤")) {
            return "{\"sizes\":[{\"name\":\"中杯\",\"delta\":0},{\"name\":\"大杯\",\"delta\":2}],"
                    + "\"spices\":[{\"name\":\"正常冰\",\"delta\":0}],"
                    + "\"extras\":[{\"name\":\"不加料\",\"delta\":0},{\"name\":\"加珍珠\",\"delta\":2}]}";
        }
        if (name.contains("面")) {
            return "{\"sizes\":[{\"name\":\"标准份\",\"delta\":0},{\"name\":\"大份\",\"delta\":2}],"
                    + "\"spices\":[{\"name\":\"不辣\",\"delta\":0},{\"name\":\"微辣\",\"delta\":0}],"
                    + "\"extras\":[{\"name\":\"不加料\",\"delta\":0},{\"name\":\"加煎蛋\",\"delta\":2}]}";
        }
        if (name.contains("鸡腿")) {
            return "{\"sizes\":[{\"name\":\"标准份\",\"delta\":0},{\"name\":\"大份\",\"delta\":4}],"
                    + "\"spices\":[{\"name\":\"不辣\",\"delta\":0},{\"name\":\"微辣\",\"delta\":0}],"
                    + "\"extras\":[{\"name\":\"不加料\",\"delta\":0},{\"name\":\"加鸡腿\",\"delta\":8}]}";
        }
        if (name.contains("青菜")) {
            return "{\"sizes\":[{\"name\":\"标准份\",\"delta\":0}],"
                    + "\"spices\":[{\"name\":\"不辣\",\"delta\":0},{\"name\":\"微辣\",\"delta\":0}],"
                    + "\"extras\":[{\"name\":\"不加料\",\"delta\":0}]}";
        }
        return "{\"sizes\":[{\"name\":\"标准份\",\"delta\":0},{\"name\":\"大份\",\"delta\":3}],"
                + "\"spices\":[{\"name\":\"不辣\",\"delta\":0},{\"name\":\"微辣\",\"delta\":0},{\"name\":\"中辣\",\"delta\":0}],"
                + "\"extras\":[{\"name\":\"不加料\",\"delta\":0},{\"name\":\"加煎蛋\",\"delta\":2},{\"name\":\"加鸡腿\",\"delta\":8}]}";
    }
}
