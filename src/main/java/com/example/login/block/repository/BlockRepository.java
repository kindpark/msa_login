package com.example.login.block.repository;

import com.example.login.block.entity.Block;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BlockRepository extends JpaRepository<Block, Long> {
    @Query(
           "select " +
            "b.blockedId " +
           "from Block b " +
           "where b.blockerId =:userId ")
    List<Long> findByBlockerId(@Param("userId") Long userId);
    // 어느쪽이든 차단했는가?(글 가리기 위함)
    @Query(
            "select case " +
                    "when b.blockerId =:userId then b.blockedId " +
                    "else b.blockerId " +
                    "end " +
                    "from Block b " +
                    "where b.blockerId=:userId or b.blockedId=:userId")
    List<Long> findByBlockedIdAndBlockerId(@Param("userId") Long userId);
    // 팔로우 거절
    @Query("select count(b) > 0 " +
            "from Block b " +
            "where (b.blockerId =:a and b.blockedId =:b) " +
            "or (b.blockerId =:b and b.blockedId=:a)")
    boolean existsBlockBetween(@Param("a") Long userA, @Param("b") Long userB);
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete " +
            "from Block b " +
            "where b.blockedId =:blockedId and b.blockerId =:blockerId")
    void deleteByBlockedIdOnBlockerId(@Param("blockerId") Long blockerId, @Param("blockedId") Long blockedId);
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Block b " +
            "where b.blockerId=:userId or b.blockedId =:userId")
    void deleteAllByUser(@Param("userId") Long userId);
}
