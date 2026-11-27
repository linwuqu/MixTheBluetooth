package com.biosensor.migratedev.ui.design.home.outline

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.biosensor.migratedev.ui.design.home.fixture.HomeFixtures

private const val PAGE_BG = 0xFFF4FBFB

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H01_未连接设备() {
    HomeScreen(HomeFixtures.H01)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1204)
@Composable
private fun H20_蓝牙权限未开启() {
    HomeScreen(HomeFixtures.H20)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H02_已连接待扫描贴片() {
    HomeScreen(HomeFixtures.H02)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1204)
@Composable
private fun H21_相机权限未开启() {
    HomeScreen(HomeFixtures.H21)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H03_准备就绪手动开始() {
    HomeScreen(HomeFixtures.H03)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H06_正在开始检测() {
    HomeScreen(HomeFixtures.H06)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H12_开始检测失败() {
    HomeScreen(HomeFixtures.H12)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H04_已开始尚未取数() {
    HomeScreen(HomeFixtures.H04)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H07_首次手动取数中() {
    HomeScreen(HomeFixtures.H07)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H13_首次取数失败() {
    HomeScreen(HomeFixtures.H13)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H16_尚无可获取数据() {
    HomeScreen(HomeFixtures.H16)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H05_已获取读数常态() {
    HomeScreen(HomeFixtures.H05)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H08_后续手动更新中() {
    HomeScreen(HomeFixtures.H08)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H14_后续更新失败() {
    HomeScreen(HomeFixtures.H14)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H15_没有新的监测节点() {
    HomeScreen(HomeFixtures.H15)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H11_趋势选点() {
    HomeScreen(HomeFixtures.H11)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1204)
@Composable
private fun H09_连接中断保留数据() {
    HomeScreen(HomeFixtures.H09)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1204)
@Composable
private fun H19_蓝牙关闭保留数据() {
    HomeScreen(HomeFixtures.H19)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1208)
@Composable
private fun H17_贴片临期() {
    HomeScreen(HomeFixtures.H17)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1208)
@Composable
private fun H10_贴片到期保留历史() {
    HomeScreen(HomeFixtures.H10)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1204)
@Composable
private fun H18_通知权限未开启() {
    HomeScreen(HomeFixtures.H18)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H22_日期下拉展开() {
    HomeScreen(HomeFixtures.H22)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H23_贴片下拉展开() {
    HomeScreen(HomeFixtures.H23)
}

@Preview(showBackground = true, backgroundColor = PAGE_BG, widthDp = 360, heightDp = 1148)
@Composable
private fun H24_所选日期无历史记录() {
    HomeScreen(HomeFixtures.H24)
}
