package org.gms.controller;

import org.gms.dao.RequiredFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.BattlePassLevelDO;
import org.gms.dao.entity.BattlePassSeasonDO;
import org.gms.dao.mapper.BattlePassLevelMapper;
import org.gms.dao.mapper.BattlePassSeasonMapper;
import org.gms.model.dto.ResultBody;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 战令 Web 后台配置：赛季与等级双轨奖励直接读写数据库，游戏侧实时读库无需重启。
 */
@RestController
@AllArgsConstructor
@RequestMapping("/battlepass")
public class BattlePassController {
    private final BattlePassSeasonMapper seasonMapper;
    private final BattlePassLevelMapper levelMapper;

    @Tag(name = "/battlepass/" + ApiConstant.LATEST)
    @Operation(summary = "获取全部赛季")
    @GetMapping("/" + ApiConstant.LATEST + "/listSeasons")
    public ResultBody<List<BattlePassSeasonDO>> listSeasons() {
        return ResultBody.success(seasonMapper.selectAll());
    }

    @Tag(name = "/battlepass/" + ApiConstant.LATEST)
    @Operation(summary = "保存赛季")
    @PostMapping("/" + ApiConstant.LATEST + "/saveSeason")
    public ResultBody<BattlePassSeasonDO> saveSeason(@RequestBody BattlePassSeasonDO data) {
        if (data.getId() == null) seasonMapper.insert(data);
        else seasonMapper.update(data);
        return ResultBody.success(data);
    }

    @Tag(name = "/battlepass/" + ApiConstant.LATEST)
    @Operation(summary = "切换赛季启用状态")
    @PostMapping("/" + ApiConstant.LATEST + "/toggleSeason/{id}")
    public ResultBody<Void> toggleSeason(@PathVariable Integer id) {
        BattlePassSeasonDO s = seasonMapper.selectOneById(id);
        if (s != null) {
            s.setEnabled(s.getEnabled() != null && s.getEnabled() == 1 ? 0 : 1);
            seasonMapper.update(s);
        }
        return ResultBody.success();
    }

    @Tag(name = "/battlepass/" + ApiConstant.LATEST)
    @Operation(summary = "获取某赛季全部等级")
    @GetMapping("/" + ApiConstant.LATEST + "/listLevels/{seasonId}")
    public ResultBody<List<BattlePassLevelDO>> listLevels(@PathVariable Integer seasonId) {
        return ResultBody.success(levelMapper.selectListByQuery(
                com.mybatisflex.core.query.QueryWrapper.create()
                        .where(RequiredFilter.eq("season_id", seasonId)).orderBy("level", true)));
    }

    @Tag(name = "/battlepass/" + ApiConstant.LATEST)
    @Operation(summary = "保存等级配置（免费/付费双轨奖励）")
    @PostMapping("/" + ApiConstant.LATEST + "/saveLevel")
    public ResultBody<BattlePassLevelDO> saveLevel(@RequestBody BattlePassLevelDO data) {
        if (data.getId() == null) levelMapper.insert(data);
        else levelMapper.update(data);
        return ResultBody.success(data);
    }

    @Tag(name = "/battlepass/" + ApiConstant.LATEST)
    @Operation(summary = "删除等级配置")
    @DeleteMapping("/" + ApiConstant.LATEST + "/deleteLevel/{id}")
    public ResultBody<Void> deleteLevel(@PathVariable Long id) {
        levelMapper.deleteById(id);
        return ResultBody.success();
    }
}
