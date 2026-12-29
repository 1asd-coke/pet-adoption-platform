import { test, expect } from '@playwright/test'

test.describe('Claw Pet 公开页面冒烟', () => {
  test('首页加载并展示待领养宠物', async ({ page }) => {
    const errors = []
    page.on('pageerror', err => errors.push(err.message))
    await page.goto('/')
    await expect(page).toHaveTitle(/Claw Pet/)
    await expect(page.getByText('待领养宠物').first()).toBeVisible()
    await expect(page.locator('.pet-card').first()).toBeVisible({ timeout: 15000 })
    expect(errors).toEqual([])
  })

  test('宠物列表与详情页', async ({ page }) => {
    await page.goto('/#/pet')
    await expect(page.getByRole('heading', { name: '宠物列表' })).toBeVisible()
    const firstCard = page.locator('.pet-card').first()
    await expect(firstCard).toBeVisible({ timeout: 15000 })
    await firstCard.click()
    await expect(page).toHaveURL(/\/pet\/detail\/\d+/)
    await expect(page.locator('.adopt-btn')).toBeVisible()
  })

  test('领养须知与小常识公开页', async ({ page }) => {
    await page.goto('/#/guide')
    await expect(page.locator('#app')).not.toBeEmpty()
    await page.goto('/#/tip')
    await expect(page.locator('#app')).not.toBeEmpty()
    await expect(page.getByText(/小常识|养宠/).first()).toBeVisible()
  })

  test('登录页渲染与后台守卫', async ({ page }) => {
    await page.goto('/#/login')
    await expect(page.getByPlaceholder('用户名')).toBeVisible()
    await expect(page.getByPlaceholder('密码')).toBeVisible()

    await page.goto('/#/admin/dashboard')
    await expect(page).toHaveURL(/\/login/)
  })
})
