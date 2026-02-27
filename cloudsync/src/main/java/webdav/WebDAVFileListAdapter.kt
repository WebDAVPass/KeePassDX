package webdav

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import core.CloudFile
import cloudsync.R

class WebDAVFileListAdapter(
    private val context: Context,
    private val onFileClicked: (CloudFile) -> Unit
) : RecyclerView.Adapter<WebDAVFileListAdapter.ViewHolder>() {

    private var files: List<CloudFile> = emptyList()

    fun setFiles(files: List<CloudFile>) {
        this.files = files
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_webdav_file, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = files[position]
        holder.bind(file)
    }

    override fun getItemCount(): Int {
        return files.size
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val fileNameTextView: TextView = itemView.findViewById(R.id.file_name)
        private val fileInfoTextView: TextView = itemView.findViewById(R.id.file_info)

        fun bind(file: CloudFile) {
            fileNameTextView.text = file.name
            fileInfoTextView.text = if (file.isDirectory) {
                "文件夹"
            } else {
                "${file.size} 字节"
            }

            itemView.setOnClickListener {
                onFileClicked(file)
            }
        }
    }
}
