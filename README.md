# AGV 调度系统 (AGV Dispatch System)

面向自动化工厂的多AGV智能调度系统，支持实时路径规划、冲突避免和大规模AGV集群管理。

## 系统架构

```
┌─────────────────┐     WebSocket/HTTP     ┌─────────────────┐
│   Map Editor    │ ◀────────────────────▶ │ Dispatch Server │
│  (Angular)      │                        │  (Java/Spring)  │
└─────────────────┘                        └────────┬────────┘
                                                     │
                                                     │ Netty TCP
                                                     │
                                            ┌────────▼────────┐
                                            │  AGV Simulator  │
                                            │  (Python)       │
                                            │  100+ AGVs      │
                                            └─────────────────┘
```

## 核心模块

### 1. Dispatch Server (调度服务器)
- **技术栈**: Java 17 + Spring Boot 3.2 + Netty 4.1
- **核心功能**:
  - 多AGV状态机管理
  - 时空A*路径规划算法
  - CBS (Conflict-Based Search) 多智能体冲突避免
  - 任务分配与调度
  - Netty TCP 服务器 (AGV通信)
  - WebSocket 实时状态推送
  - REST API 接口

**核心文件**:
- [PathPlanningService.java](dispatch-server/src/main/java/com/agv/dispatch/service/PathPlanningService.java) - 时空A*算法实现
- [CBSService.java](dispatch-server/src/main/java/com/agv/dispatch/service/CBSService.java) - 冲突检测与解决
- [TaskDispatcher.java](dispatch-server/src/main/java/com/agv/dispatch/service/TaskDispatcher.java) - 任务调度器
- [NettyTCPServer.java](dispatch-server/src/main/java/com/agv/dispatch/netty/NettyTCPServer.java) - AGV通信服务器

### 2. Map Editor (地图编辑器)
- **技术栈**: Angular 17 + Canvas API
- **核心功能**:
  - 可视化拓扑地图编辑
  - 节点类型支持: 普通节点、充电站、取货点、卸货点、交叉点
  - 路径方向: 单向/双向
  - 拖拽式节点编辑
  - 地图保存与加载

**核心文件**:
- [map-editor.component.ts](map-editor/src/app/components/map-editor/map-editor.component.ts) - Canvas编辑器核心
- [map-list.component.ts](map-editor/src/app/components/map-list/map-list.component.ts) - 地图列表管理

### 3. AGV Simulator (AGV模拟器)
- **技术栈**: Python 3.11 + Twisted
- **核心功能**:
  - 模拟100+台AGV同时运行
  - 真实运动学模拟
  - 电池消耗与充电模拟
  - 任务执行与状态上报
  - 可配置AGV数量和行为参数

**核心文件**:
- [agv.py](agv-simulator/agv.py) - AGV状态机与运动模拟
- [simulator.py](agv-simulator/simulator.py) - Twisted网络客户端

## 算法说明

### 时空A*算法 (Spatio-Temporal A*)
传统A*算法仅考虑空间维度，时空A*在状态空间中增加时间维度：
- 状态表示: `(node_id, time_step)`
- 支持等待操作（原地等待一个时间步）
- 避免顶点冲突和边冲突

### CBS 算法 (Conflict-Based Search)
多智能体路径规划的最优解算法：
1. 为每个AGV独立规划路径
2. 检测冲突（顶点冲突、边冲突、跟随冲突）
3. 构建约束树，为冲突AGV增加约束
4. 重新规划直到找到无冲突解

## 快速开始

### 方式一: Docker Compose (推荐)

```bash
# 启动所有服务
docker-compose up -d

# 查看服务状态
docker-compose ps

# 停止服务
docker-compose down
```

访问地址:
- 地图编辑器: http://localhost:4200
- 后端API: http://localhost:8080
- AGV通信端口: 9000

### 方式二: 本地开发运行

#### 1. 启动 Dispatch Server
```bash
cd dispatch-server
mvn spring-boot:run
```

#### 2. 启动 Map Editor
```bash
cd map-editor
npm install
npm start
```

#### 3. 启动 AGV Simulator
```bash
cd agv-simulator
pip install -r requirements.txt
python main.py
```

## REST API 接口

### 地图管理
- `GET /api/maps` - 获取所有地图
- `GET /api/maps/{id}` - 获取指定地图
- `POST /api/maps` - 创建新地图
- `PUT /api/maps/{id}` - 更新地图
- `DELETE /api/maps/{id}` - 删除地图

### AGV管理
- `GET /api/agvs` - 获取所有AGV状态
- `GET /api/agvs/{id}` - 获取指定AGV
- `POST /api/agvs` - 注册新AGV

### 任务管理
- `GET /api/tasks/pending` - 待处理任务列表
- `GET /api/tasks/active` - 进行中任务列表
- `POST /api/tasks` - 创建新任务
- `PUT /api/tasks/{id}/complete` - 标记任务完成

### 路径规划
- `POST /api/path-planning/single` - 单车路径规划
- `POST /api/path-planning/multi` - 多车协同路径规划

## WebSocket 实时推送

- `ws://localhost:8080/ws/agv-status` - AGV实时状态推送
  - 推送频率: 500ms
  - 数据格式: JSON数组，包含所有AGV状态

## AGV TCP 通信协议

### 消息格式
```
┌──────────┬────────────────┐
│ 长度(4B) │  JSON 数据     │
└──────────┴────────────────┘
```

### 消息类型
- `HEARTBEAT` - 心跳包 (2秒/次)
- `POSITION_REPORT` - 位置上报
- `STATUS_REPORT` - 状态上报
- `TASK_ACK` - 任务确认
- `TASK_COMPLETE` - 任务完成
- `COMMAND` - 服务器下发指令

## 配置参数

### Dispatch Server
```yaml
netty:
  tcp-server:
    port: 9000              # AGV通信端口
    boss-threads: 2         # 主线程数
    worker-threads: 16      # 工作线程数

agv:
  dispatch:
    max-agvs: 200           # 最大AGV数量
    speed-m-per-s: 1.0      # 速度 (m/s)
    low-battery-threshold: 20.0  # 低电量阈值 (%)
```

### AGV Simulator
```bash
DISPATCH_SERVER_HOST=localhost   # 调度服务器地址
DISPATCH_SERVER_PORT=9000        # 调度服务器端口
AGV_COUNT=100                    # AGV数量
START_DELAY=0.1                  # 启动间隔 (秒)
```

## 性能指标

- 单服务器支持AGV数量: 200+
- 路径规划响应时间: < 100ms (10车规模)
- CBS求解时间: < 5s (20车规模)
- 位置更新频率: 10Hz

## 扩展建议

1. **增加障碍物检测**: 在路径规划中加入动态障碍物
2. **优化CBS算法**: 实现ICBS (Improved CBS) 或 ECBS (Enhanced CBS)
3. **增加预测模块**: 基于历史数据预测AGV到达时间
4. **分布式部署**: 使用Redis共享状态，支持多服务器部署
5. **可视化监控**: 增加实时AGV位置监控面板

## 许可证

MIT License
