# Nginx reverse proxy. The application vhost itself is rendered by Ansible.
class hostbase::webserver {

  require hostbase::baseline

  package { 'nginx':
    ensure  => installed,
    require => Exec['apt-update'],
  }

  # The stock default site shadows the app vhost on plain IP access.
  file { '/etc/nginx/sites-enabled/default':
    ensure  => absent,
    require => Package['nginx'],
    notify  => Service['nginx'],
  }

  service { 'nginx':
    ensure  => running,
    enable  => true,
    require => Package['nginx'],
  }
}
