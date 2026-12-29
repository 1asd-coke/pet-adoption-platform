import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import DeveloperCard from '../DeveloperCard.vue'
import { developer } from '@/config/developer'

describe('DeveloperCard 组件', () => {
  it('默认收起并隐藏含占位符的条目', async () => {
    const wrapper = mount(DeveloperCard)
    expect(wrapper.classes()).toContain('is-collapsed')
    expect(wrapper.text()).toContain(developer.name)

    const expected = developer.items.filter(it => it.value && !String(it.value).includes('填'))
    await wrapper.find('.dev-head').trigger('click')
    expect(wrapper.classes()).not.toContain('is-collapsed')
    expect(wrapper.findAll('.dev-list li')).toHaveLength(expected.length)
  })
})
