package com.wsk.dao;

import com.wsk.pojo.GoodsCar;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface GoodsCarMapper {
    int deleteByPrimaryKey(Integer id);

    int insert(GoodsCar record);

    int insertSelective(GoodsCar record);

    GoodsCar selectByPrimaryKey(Integer id);

    int updateByPrimaryKeySelective(GoodsCar record);

    int updateByPrimaryKey(GoodsCar record);

    List<GoodsCar> selectByUid(int uid);

    GoodsCar selectByUidAndIdForUpdate(@Param("uid") int uid, @Param("id") int id);

    GoodsCar selectByUidAndSidForUpdate(@Param("uid") int uid, @Param("sid") int sid);

    List<GoodsCar> selectByUidAndIdsForUpdate(@Param("uid") int uid, @Param("ids") List<Integer> ids);

    int updateQuantityByUid(GoodsCar record);

    int deactivateByUidAndIds(@Param("uid") int uid, @Param("ids") List<Integer> ids);
}
