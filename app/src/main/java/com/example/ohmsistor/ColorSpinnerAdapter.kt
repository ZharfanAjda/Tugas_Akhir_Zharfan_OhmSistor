package com.example.ohmsistor

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView

class ColorSpinnerAdapter(
    context: Context,
    private val names: List<String>,
    private val colors: List<Int>
) : ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, names) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        return makeView(position, convertView, parent)
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        return makeView(position, convertView, parent)
    }

    private fun makeView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(context)
            .inflate(R.layout.item_color_spinner, parent, false)
        val colorDot = view.findViewById<View>(R.id.colorDot)
        val txtName  = view.findViewById<TextView>(R.id.txtColorName)
        colorDot.setBackgroundColor(colors[position])
        txtName.text = names[position]
        // Selalu putih agar terbaca di semua warna background
        txtName.setTextColor(Color.WHITE)
        // Background gelap agar kontras dengan semua warna gelang
        view.setBackgroundColor(Color.parseColor("#1E1E2E"))
        return view
    }
}